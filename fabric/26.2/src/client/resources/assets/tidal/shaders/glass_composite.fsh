#version 330

const int MAX_SHAPES = 192;

uniform sampler2D uBackdrop;
uniform sampler2D uBackdropRaw;

layout(std140) uniform GlassParams {
    vec2 uScreenSize;
    vec2 uCursorPos;
    float uTime;
    float uBackdropDim;
    float uLightTheme;
    float uFlipY;
    int uShapeCount;
    int uQuality;
    int _pad0;
    int _pad1;
};

layout(std140) uniform ShapeData {
    vec4 uShapes[MAX_SHAPES * 4];
};

in vec2 texCoord;
out vec4 fragColor;

float roundedBoxSdf(vec2 point, vec2 halfSize, float radius) {
    vec2 q = abs(point) - halfSize + radius;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
}

float angleDiff(float a, float b) {
    float d = mod(a - b + 3.14159265, 6.2831853) - 3.14159265;
    return abs(d);
}

float sectorSdf(vec2 rel, float innerR, float outerR, float centerAngle, float halfAngle,
                float upY, out vec2 outNormal) {
    float distR = length(rel);
    float ringD = max(innerR - distR, distR - outerR);
    // Angle in screen space aligned with Minecraft's 0=right, 90=down degrees.
    float screenY = rel.y * (-upY);
    float ang = atan(screenY, rel.x);
    float ad = angleDiff(ang, centerAngle);
    float angDist = (ad - halfAngle) * max(distR, 1.0);
    float d = max(ringD, angDist);
    vec2 radialN = distR > 0.001 ? rel / distR : vec2(0.0, 1.0);
    if (ringD >= angDist) {
        outNormal = distR > (innerR + outerR) * 0.5 ? radialN : -radialN;
    } else {
        float sideSign = sin(ang - centerAngle) >= 0.0 ? 1.0 : -1.0;
        outNormal = vec2(-radialN.y, radialN.x) * sideSign * (-upY);
    }
    return d;
}

vec2 roundedBoxNormal(vec2 point, vec2 halfSize, float radius) {
    // Analytical outward normal for a rounded rectangle SDF.
    vec2 q = abs(point) - halfSize + radius;
    vec2 s = sign(point);
    if (s.x == 0.0) s.x = 1.0;
    if (s.y == 0.0) s.y = 1.0;
    if (q.x > 0.0 && q.y > 0.0) {
        return normalize(q) * s;
    }
    if (q.x > q.y) {
        return vec2(s.x, 0.0);
    }
    return vec2(0.0, s.y);
}

float interleavedGradientNoise(vec2 p) {
    return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
}

vec3 adjustSaturation(vec3 color, float saturation) {
    float luma = dot(color, vec3(0.2126, 0.7152, 0.0722));
    return clamp(mix(vec3(luma), color, saturation), 0.0, 1.0);
}

vec4 blendOver(vec4 dst, vec3 srcRgb, float srcAlpha) {
    float a = clamp(srcAlpha, 0.0, 1.0);
    if (a <= 0.0005) return dst;
    float outA = a + dst.a * (1.0 - a);
    vec3 outPre = srcRgb * a + dst.rgb * dst.a * (1.0 - a);
    return vec4(outPre / max(outA, 0.0001), outA);
}

vec3 sampleBackdropLayer(vec2 uv, float blurMix) {
    vec2 safeUv = clamp(uv, 0.0015, 0.9985);
    vec3 blurred = texture(uBackdrop, safeUv).rgb;
    vec3 raw = texture(uBackdropRaw, safeUv).rgb;
    return mix(raw, blurred, clamp(blurMix, 0.0, 1.0));
}

void main() {
    vec2 pixel = texCoord * uScreenSize;
    float uiScale = max(1.0, uScreenSize.y / 1080.0);
    // In Vulkan top-down viewport +Y is down; in OpenGL bottom-up viewport +Y is up.
    float upY = uFlipY > 0.5 ? -1.0 : 1.0;
    vec2 keyLight = normalize(vec2(-0.55, 0.83 * upY));
    vec2 fillLight = -keyLight;
    float shimmer = uTime > 0.0 ? (0.5 + 0.5 * sin(uTime * 0.55 + texCoord.x * 2.2 + texCoord.y * 1.4)) : 0.5;
    // Screen-level calm backdrop dim rendered behind all glass surfaces.
    vec4 outColor = vec4(0.0, 0.0, 0.0, clamp(uBackdropDim, 0.0, 1.0));

    for (int i = 0; i < MAX_SHAPES; i++) {
        if (i >= uShapeCount) break;
        int base = i * 4;
        vec4 rect = uShapes[base];
        vec4 p1 = uShapes[base + 1];
        vec4 p2 = uShapes[base + 2];
        vec4 p3 = uShapes[base + 3];

        float kind = p3.x;
        vec2 halfSize = rect.zw * 0.5;
        vec2 center = rect.xy + halfSize;
        float radius = min(p1.x, min(halfSize.x, halfSize.y));
        vec2 rel = pixel - center;
        float dist = roundedBoxSdf(rel, halfSize, radius);

        if (kind < 0.5) {
            // --- Liquid Glass surface ---
            float fade = clamp(p3.y, 0.0, 1.0);
            if (fade <= 0.002) continue;
            float refractStrength = p3.z;
            float elevation = p3.w;

            // Soft outer contact/ambient drop shadow for physical Z-lift.
            if (elevation > 0.05 && dist > -2.0) {
                float shadowSpread = (6.0 + elevation * 9.0) * uiScale;
                float shadowOffsetY = (1.5 + elevation * 2.4) * uiScale * upY;
                float shadowDist = roundedBoxSdf(rel + vec2(0.0, shadowOffsetY), halfSize, radius);
                if (shadowDist < shadowSpread * 2.2) {
                    float s = 1.0 - smoothstep(-2.0 * uiScale, shadowSpread * 1.9, shadowDist);
                    float shadowAlpha = s * s * (0.10 + elevation * 0.055) * (1.0 - smoothstep(-1.0, 0.5, -dist)) * fade;
                    shadowAlpha *= mix(1.0, 0.55, uLightTheme);
                    outColor = blendOver(outColor, vec3(0.02, 0.02, 0.04), shadowAlpha);
                }
            }

            float aa = 1.0;
            float mask = 1.0 - smoothstep(-aa * 0.5, aa * 0.5, dist);
            if (mask <= 0.001) continue;

            float tintAlpha = clamp(p1.y, 0.0, 1.0);
            float blurStrength = clamp(p1.z, 0.0, 1.0);
            float topHighlight = p1.w;
            vec3 tintColor = p2.rgb;
            float borderAlpha = clamp(p2.a, 0.0, 1.0);

            vec2 local = (pixel - rect.xy) / max(rect.zw, vec2(1.0));
            // Normalize topDist so 0.0 is always the top edge and 1.0 is the bottom edge.
            float topDist = uFlipY > 0.5 ? clamp(local.y, 0.0, 1.0) : clamp(1.0 - local.y, 0.0, 1.0);
            vec2 normal = roundedBoxNormal(rel, halfSize, radius);

            // Clear liquid glass: light softening instead of heavy milky frost.
            float blurMix = blurStrength * mix(0.46, 0.38, uLightTheme);
            float tintMix = clamp(tintAlpha * mix(0.56, 0.64, uLightTheme), 0.10, 0.74);

            // Curved optical lens bevel width scales cleanly with surface size & DPI.
            float minDim = min(rect.z, rect.w);
            float bevel = clamp(minDim * 0.28, 7.0 * uiScale, 42.0 * uiScale);
            float edgeT = clamp(-dist / max(bevel, 1.0), 0.0, 1.0);
            float invEdge = 1.0 - edgeT;
            float lensProfile = pow(invEdge, 1.75);
            float edgeRim = smoothstep(0.0, 1.0, invEdge);

            // Strong sculpted lens magnification across the rounded bevel & subtle dome.
            vec2 domeDir = rel / max(halfSize, vec2(1.0));
            float domeFalloff = 1.0 - clamp(length(domeDir) * 0.60, 0.0, 1.0);
            float refractPx = min((7.5 + refractStrength * 22.0) * uiScale, minDim * 0.34);
            vec2 refractShift = -normal * (lensProfile * refractPx)
                    - domeDir * (refractStrength * 3.4 * uiScale * (1.0 - domeFalloff));

            // Edges stay ultra-clear so refracted blocks visibly bend around corners.
            float rimClarity = 1.0 - lensProfile * clamp(0.68 + refractStrength * 0.24, 0.0, 0.88);
            float effectiveBlur = blurMix * rimClarity;
            vec2 baseUv = texCoord + refractShift / max(uScreenSize, vec2(1.0));

            // Refined prismatic chromatic dispersion along the curved bevel.
            float dispScale = uQuality >= 2 ? 0.28 : 0.18;
            vec2 dispOffset = (normal * lensProfile * refractPx * dispScale)
                    / max(uScreenSize, vec2(1.0));
            vec3 backdrop;
            if (lensProfile > 0.03 && refractStrength > 0.02) {
                float dispBlur = max(effectiveBlur, 0.14);
                float r = sampleBackdropLayer(baseUv + dispOffset, dispBlur).r;
                float g = sampleBackdropLayer(baseUv, effectiveBlur).g;
                float b = sampleBackdropLayer(baseUv - dispOffset, dispBlur).b;
                backdrop = vec3(r, g, b);
            } else {
                backdrop = sampleBackdropLayer(baseUv, effectiveBlur);
            }

            // Apple-style vibrancy: crisp, lush color transmission through clear glass.
            float vibrancy = mix(1.38, 1.26, uLightTheme);
            backdrop = adjustSaturation(backdrop, vibrancy);

            // Subtle optical contrast & cool crystal clarity.
            backdrop = mix(
                    backdrop * 1.05 + vec3(0.010, 0.016, 0.028) * (1.0 - uLightTheme),
                    mix(backdrop, vec3(1.0), 0.14),
                    uLightTheme);

            // Vertical thickness tint gradient: ultra-clear upper face, anchored lower rim.
            float verticalGrad = mix(0.80, 1.12, topDist);
            vec3 glassColor = mix(backdrop, tintColor, clamp(tintMix * verticalGrad, 0.0, 0.85));

            // Internal liquid caustic bounce along the bevel opposite the key light.
            float lightDot = dot(normal, keyLight);
            float causticDot = max(0.0, dot(normal, fillLight));
            float innerGlowBand = pow(lensProfile, 1.65);
            float keyCatch = max(0.0, lightDot) * innerGlowBand;
            float causticGlow = causticDot * innerGlowBand;

            vec3 specularTint = mix(vec3(0.96, 0.98, 1.0), vec3(1.0), uLightTheme);
            vec3 causticTint = mix(vec3(0.72, 0.84, 1.0), vec3(0.94, 0.98, 1.0), uLightTheme);
            glassColor += specularTint * keyCatch * (0.20 + topHighlight * 0.95 + shimmer * 0.04);
            glassColor += causticTint * causticGlow * (0.11 + topHighlight * 0.50);

            // Crisp glossy diagonal reflection ribbon across the curved upper pane.
            float diagCoord = local.x * 0.45 + topDist * 1.15;
            float glossRibbon = (1.0 - smoothstep(0.0, 0.16, topDist))
                    * (0.55 + 0.45 * (1.0 - abs(local.x - 0.35) * 1.8));
            float secondaryBand = smoothstep(0.18, 0.32, diagCoord)
                    * (1.0 - smoothstep(0.32, 0.52, diagCoord)) * 0.04;
            glassColor += specularTint * (glossRibbon * (0.055 + topHighlight * 0.54) + secondaryBand);

            // Cursor-reactive specular glint along the crystal surface and bevel.
            vec2 toCursor = pixel - uCursorPos;
            float cursorDist = length(toCursor);
            float cursorRadius = 130.0 * uiScale;
            if (cursorDist < cursorRadius) {
                float cFalloff = 1.0 - cursorDist / cursorRadius;
                cFalloff = cFalloff * cFalloff;
                glassColor += specularTint * cFalloff * (0.055 + 0.18 * edgeRim) * (1.0 - 0.30 * uLightTheme);
            }

            // Physical glass wall thickness: subtle dark inner groove opposite the key light.
            float innerThickness = smoothstep(-3.0 * uiScale, -0.5 * uiScale, dist)
                    * (1.0 - smoothstep(-0.5 * uiScale, 0.25 * uiScale, dist));
            float darkBevel = max(0.0, -lightDot) * innerThickness;
            glassColor *= 1.0 - darkBevel * mix(0.24, 0.14, uLightTheme);

            // Bright razor-sharp double Fresnel rim highlight.
            float strokeHalf = max(0.75, 0.65 * uiScale);
            float rimStroke = 1.0 - smoothstep(
                    max(0.0, strokeHalf - aa * 0.45),
                    strokeHalf + aa * 0.45,
                    abs(dist + strokeHalf * 0.35));
            float rimDirWeight = mix(0.50, 1.0, pow(max(0.0, lightDot) * 0.5 + 0.5, 1.25));
            float oppositeRim = pow(causticDot, 1.9) * 0.62;
            float cursorRim = 0.0;
            if (cursorDist < cursorRadius * 1.2) {
                float cr = 1.0 - cursorDist / (cursorRadius * 1.2);
                cursorRim = cr * cr * 0.55;
            }
            float rimStrength = rimStroke * clamp(
                    (0.38 + 0.52 * borderAlpha) * (rimDirWeight + oppositeRim + cursorRim),
                    0.0, 1.0);
            // Delicate inner specular line inset by ~2px for real beveled glass feel.
            float innerLine = (1.0 - smoothstep(0.0, max(0.9, 0.9 * uiScale), abs(dist + 2.2 * uiScale)))
                    * max(0.0, lightDot) * 0.22;
            vec3 rimColor = mix(
                    mix(vec3(0.90, 0.94, 1.0), vec3(1.0), max(0.0, lightDot)),
                    vec3(1.0, 1.0, 1.0),
                    uLightTheme * 0.85);
            float outerHairline = (1.0 - smoothstep(
                    0.0, max(0.85, 0.85 * uiScale), abs(dist - 0.6 * uiScale)))
                    * mix(0.30, 0.18, uLightTheme);
            glassColor = mix(glassColor, vec3(0.04, 0.05, 0.08), outerHairline * 0.45);
            glassColor += rimColor * innerLine;
            glassColor = mix(glassColor, rimColor, rimStrength * mix(0.94, 0.96, uLightTheme));

            // Fine dithering suppresses 8-bit banding across smooth frosted gradients.
            float dither = (interleavedGradientNoise(gl_FragCoord.xy) - 0.5) / 255.0;
            glassColor = clamp(glassColor + dither, 0.0, 1.0);

            outColor = blendOver(outColor, glassColor, mask * fade);
        } else if (kind < 1.5) {
            // --- Standalone anti-aliased SDF rounded rectangle / border ---
            float fade = clamp(p3.w, 0.0, 1.0);
            if (fade <= 0.002) continue;
            float aa = 1.0;
            float halfStroke = max(p1.y, 0.75) * 0.5;
            float borderCoverage = 1.0 - smoothstep(
                    max(0.0, halfStroke - aa * 0.5),
                    halfStroke + aa * 0.5, abs(dist));
            float fillCoverage = 1.0 - smoothstep(-aa * 0.5, aa * 0.5, dist);
            float borderAlpha = borderCoverage * clamp(p1.z, 0.0, 1.0) * fade;
            float fillAlpha = fillCoverage * clamp(p1.w, 0.0, 1.0) * fade * (1.0 - borderAlpha);
            float alpha = borderAlpha + fillAlpha;
            if (alpha <= 0.001) continue;
            vec3 borderRgb = p2.rgb;
            vec3 fillRgb = vec3(p2.a, p3.y, p3.z);
            vec3 shapeRgb = (borderRgb * borderAlpha + fillRgb * fillAlpha) / max(alpha, 0.0001);
            outColor = blendOver(outColor, shapeRgb, alpha);
        } else {
            // --- Anti-aliased Liquid Glass radial ring sector ---
            float fade = clamp(p3.y, 0.0, 1.0);
            if (fade <= 0.002) continue;
            vec2 sCenter = rect.xy;
            float innerR = rect.z;
            float outerR = rect.w;
            float centerAng = p1.x;
            float halfAng = p1.y;
            float hoverGlow = clamp(p1.z, 0.0, 1.0);
            float borderAlpha = clamp(p1.w, 0.0, 1.0);
            vec3 tintColor = p2.rgb;
            float tintAlpha = clamp(p2.a, 0.0, 1.0);
            float refractStrength = p3.z;
            float elevation = p3.w;

            vec2 sRel = pixel - sCenter;
            vec2 sNormal;
            float sDist = sectorSdf(sRel, innerR, outerR, centerAng, halfAng, upY, sNormal);

            // Soft outer drop shadow around the sector ring.
            if (elevation > 0.05 && sDist > -2.0) {
                float shadowSpread = (7.0 + elevation * 8.0) * uiScale;
                if (sDist < shadowSpread * 2.0) {
                    float s = 1.0 - smoothstep(-2.0 * uiScale, shadowSpread * 1.8, sDist);
                    float shadowAlpha = s * s * (0.12 + elevation * 0.05)
                            * (1.0 - smoothstep(-1.0, 0.5, -sDist)) * fade;
                    outColor = blendOver(outColor, vec3(0.02, 0.02, 0.04), shadowAlpha);
                }
            }

            float aa = 1.0;
            float mask = 1.0 - smoothstep(-aa * 0.5, aa * 0.5, sDist);
            if (mask <= 0.001) continue;

            float bandWidth = max(14.0 * uiScale, (outerR - innerR) * 0.32);
            float edgeT = clamp(-sDist / bandWidth, 0.0, 1.0);
            float invEdge = 1.0 - edgeT;
            float lensProfile = pow(invEdge, 1.70);
            float refractPx = (7.5 + refractStrength * 20.0) * uiScale;
            vec2 baseUv = texCoord - sNormal * (lensProfile * refractPx) / max(uScreenSize, vec2(1.0));
            float effectiveBlur = mix(0.28, 0.08, lensProfile);
            float dispScale = uQuality >= 2 ? 0.28 : 0.18;
            vec2 dispOffset = (sNormal * lensProfile * refractPx * dispScale) / max(uScreenSize, vec2(1.0));
            float dispBlur = max(effectiveBlur, 0.14);
            vec3 backdrop = vec3(
                    sampleBackdropLayer(baseUv + dispOffset, dispBlur).r,
                    sampleBackdropLayer(baseUv, effectiveBlur).g,
                    sampleBackdropLayer(baseUv - dispOffset, dispBlur).b);
            backdrop = adjustSaturation(backdrop, mix(1.40, 1.26, uLightTheme));
            backdrop = backdrop * (1.06 + hoverGlow * 0.16) + vec3(0.012, 0.020, 0.036);

            vec3 glassColor = mix(backdrop, tintColor, clamp(tintAlpha * 0.60 + hoverGlow * 0.14, 0.0, 0.72));
            float lightDot = dot(sNormal, keyLight);
            float causticDot = max(0.0, dot(sNormal, fillLight));
            float innerGlow = pow(lensProfile, 1.6);
            glassColor += vec3(0.95, 0.98, 1.0) * (max(0.0, lightDot) * innerGlow * (0.24 + hoverGlow * 0.20));
            glassColor += vec3(0.72, 0.86, 1.0) * (causticDot * innerGlow * (0.12 + hoverGlow * 0.12));

            float strokeHalf = max(0.75, 0.68 * uiScale);
            float rimStroke = 1.0 - smoothstep(
                    max(0.0, strokeHalf - aa * 0.45),
                    strokeHalf + aa * 0.45,
                    abs(sDist + strokeHalf * 0.35));
            float rimWeight = mix(0.50, 1.0, pow(max(0.0, lightDot) * 0.5 + 0.5, 1.2));
            float rimStrength = rimStroke * clamp(
                    (0.38 + 0.52 * borderAlpha + hoverGlow * 0.28) * (rimWeight + causticDot * 0.48),
                    0.0, 1.0);
            glassColor = mix(glassColor, vec3(0.96, 0.98, 1.0), rimStrength * 0.96);
            float dither = (interleavedGradientNoise(gl_FragCoord.xy) - 0.5) / 255.0;
            glassColor = clamp(glassColor + dither, 0.0, 1.0);
            outColor = blendOver(outColor, glassColor, mask * fade);
        }
    }

    fragColor = outColor;
}
