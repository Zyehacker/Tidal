#version 330

// Tsunami - reprojection pass of motion-vector frame generation.
//
// The baked vectors (fg_mvec.fsh) are BACKWARD and anchored at the output
// pixels of the final synthetic frame, so this pass is reprojection, not a
// forward warp: output pixel q at timeline position t samples its source in
// the captured frame at
//
//     uvSource(q, t) = q + mv(q) * t
//
// exact at t = 1, linearly interpolated in between.
//
// The FIRST-PERSON HAND must not move with the world: it is view-locked, but it
// is not part of the captured world depth (vanilla clears the depth buffer
// before drawing the hand), so its baked vectors belong to the occluded world
// geometry behind it and would smear the hand across the screen. The post-hand
// depth copy (HandDepthSampler) marks the hand's pixels (depth < 1); output
// hand pixels are taken unwarped from the finished frame, and sources that land
// on the hand fall back to the finished frame as well (there is no hand-free
// world color to sample).
//
// View-locked content (HUD, hand, translucent hotbar frames) is preserved via
// the per-pixel world contribution k estimated from the finished and raw-world
// captures - see main() below.

uniform sampler2D InSampler;        // scene capture (world + hand, warped input)
uniform sampler2D HudSampler;       // finished frame (world + hand + HUD)
uniform sampler2D PrevHudSampler;   // finished frame of the OTHER world frame
uniform sampler2D WorldDstSampler;  // world capture of the OTHER frame (no overlay)
uniform sampler2D MvSampler;               // 16-bit backward motion vectors (nearest)
uniform sampler2D HandDepthSampler;        // hand depth at the source-frame time
uniform sampler2D CurrentHandDepthSampler; // hand depth at the current real-frame time

// NOTE: named FgParams, NOT FgConfig like fg_mvec.fsh - same-named uniform
// blocks across pipelines collided at the device level (the warp passes
// silently read the BAKE's UBO, so every synthetic walked the full gap).
layout(std140) uniform FgParams
{
    vec4 Params; // x = t (0..1), yzw unused
};

in vec2 texCoord;

out vec4 fragColor;

const float MV_RANGE = 1.0;
const float HAND_DEPTH_EPS = 1.0 / 8192.0;
/**
 * Maximum plausible per-frame screen motion in UV units. At 144 real fps and
 * 720p a fast pan is ~0.02; this cap is deliberately generous. Anything larger
 * is a broken/never-written vector - sampling along it would smear the image
 * (the oval artifact); holding the finished frame's pixel is always the better
 * fallback and is invisible at high real frame rates.
 */
const float MV_MAX_PLAUSIBLE = 0.25;

vec2 decode(vec4 enc) {
    vec2 norm = enc.xy + enc.zw / 255.0;       // [0,1]
    // A never-written (zeroed) buffer must mean "no motion", not the full-range
    // vector -1: guard the degenerate case so a cleared/failed MV bake can
    // never smear the frame diagonally.
    vec2 mv = (norm * 2.0 - 1.0) * MV_RANGE;   // UV units
    return mix(mv, vec2(0.0), step(norm, vec2(1.0 / 255.0)));
}

void main() {
    vec4 hud = texture(HudSampler, texCoord);           // finished frame of the SOURCE frame
    vec4 hudNext = texture(PrevHudSampler, texCoord);   // finished frame of the OTHER frame
    vec4 worldDst = texture(WorldDstSampler, texCoord); // world of the OTHER frame (no overlay)

    float t = Params.x;
    // Raw decoded vector, before the plausibility zeroing: the scene-cut guard
    // below needs the REAL motion magnitude - zeroed vectors would disable it
    // exactly on the frames where broken vectors matter most.
    vec2 mvUnclamped = decode(texture(MvSampler, texCoord));
    vec2 mv = mvUnclamped;

    // Implausible motion = broken vector (bake failure, encoder mismatch,
    // NaN from a degenerate unprojection): never walk along it - keep the
    // finished frame's pixel instead. The comparison is NaN-safe: NaN fails
    // every comparison, and step() with NaN input yields 0, so the explicit
    // !(x <= limit) form is required to catch NaN vectors.
    float mvLength = length(mv);
    float bad = step(MV_MAX_PLAUSIBLE, mvLength);
    if (!(mvLength <= MV_MAX_PLAUSIBLE)) {
        // Do not let NaN/Inf reach texture coordinates: multiplying such a
        // vector by zero still produces NaN and can turn the synthetic pixel
        // black on some drivers. Keep the captured frame for this pixel.
        fragColor = hud;
        return;
    }

    // Out-of-bounds sources (disocclusions, too-fast motion): sampling the
    // CLAMPED edge stretches the border row/column into a streak. Hold the
    // finished frame's pixel there instead - invisible at high real fps.
    vec2 uvUnclamped = texCoord + mv * t;
    vec2 uvSrc = clamp(uvUnclamped, vec2(0.0), vec2(1.0));
    float outside = step(0.0, max(-uvUnclamped.x, -uvUnclamped.y))
            + step(0.0, max(uvUnclamped.x - 1.0, uvUnclamped.y - 1.0));
    if (!(uvUnclamped.x == uvUnclamped.x) || !(uvUnclamped.y == uvUnclamped.y)
            || abs(uvUnclamped.x) > 1e20 || abs(uvUnclamped.y) > 1e20) {
        fragColor = hud;
        return;
    }
    vec4 world = texture(InSampler, uvSrc);

    // ------------------------------------------------------------------
    // Per-pixel world contribution k (0 = opaque/view-locked, 1 = world).
    // Estimate it with least squares across RGB instead of taking the noisiest
    // single channel ratio; this reduces crosshair/UI edge flicker.
    vec3 worldSource = texture(InSampler, texCoord).rgb;
    vec3 dWorld = worldDst.rgb - worldSource;
    vec3 dHud = hudNext.rgb - hud.rgb;
    const float DEAD = 2.0 / 255.0;
    float worldDeltaSq = dot(dWorld, dWorld);
    float k = worldDeltaSq > DEAD * DEAD
            ? clamp(dot(dHud, dWorld) / worldDeltaSq, 0.0, 1.0)
            : 0.0;
    if (!(k == k)) {
        k = 0.0; // NaN-safe: NaN fails every comparison
    }
    // Scene cut / teleport: the finished captures differ far more than any
    // continuous camera motion can explain - hold the finished frame (one
    // frame of the old content is invisible at high real frame rates, while
    // warping across a cut smears two unrelated images together).
    //
    // GATED ON MOTION: the threshold fires only when the motion vectors say
    // the camera moved substantially between the two real frames. A fast PAN
    // also pushes high-contrast static HUD/terrain edges past the raw
    // threshold (dHud is the full frame-to-frame delta there, not just the
    // overlay change), which used to freeze big high-contrast patches of the
    // image on every synthetic frame - the "broken graphics" blocks. The
    // motion gate re-enables the guard on real cuts (teleports, dimension
    // change): there the camera jumps far more than one frame of motion.
    float cut = step(0.4, max(abs(dHud.r), max(abs(dHud.g), abs(dHud.b))))
            * step(0.0025, length(mvUnclamped));
    k = min(k, 1.0 - cut);
    // Broken vectors never warp.
    k = min(k, 1.0 - bad);
    // Out-of-bounds / disoccluded sources never warp (no edge streaks).
    k = min(k, 1.0 - min(outside, 1.0));

    // Hand pixels: view-locked, so the finished frame's hand is exact for
    // camera motion. Covers the output hand pixels AND sources that landed on
    // the hand region of the capture.
    float handAtSource = step(texture(HandDepthSampler, uvSrc).r, 1.0 - HAND_DEPTH_EPS);
    float handAtCurrent = step(texture(CurrentHandDepthSampler, texCoord).r, 1.0 - HAND_DEPTH_EPS);
    float hand = mix(handAtSource, handAtCurrent, t);
    k = min(k, 1.0 - hand);

    // Preserve the HUD/crosshair's exact overlay color while replacing only
    // its moving world contribution; plain mix() attenuates antialiased edges.
    vec3 composited = hud.rgb + k * (world.rgb - worldSource);
    // The view-locked hand has no motion vectors of its own. Blend its two
    // captured poses to avoid freezing the swing/use animation to one endpoint.
    vec3 handBlend = mix(hud.rgb, hudNext.rgb, t);
    composited = mix(composited, handBlend, hand);
    if (!(composited.r == composited.r) || !(composited.g == composited.g)
            || !(composited.b == composited.b)
            || abs(composited.r) > 65504.0 || abs(composited.g) > 65504.0
            || abs(composited.b) > 65504.0) {
        fragColor = hud;
        return;
    }
    fragColor = vec4(composited, hud.a);
}
