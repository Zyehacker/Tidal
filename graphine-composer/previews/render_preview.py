"""Numpy mirror of shaders/graphine_ui.fsh + graphine_sdf.glsl.
Renders the Frost glass look over a synthetic colourful backdrop so the shader maths can be
checked without a Minecraft client. Run: python render_preview.py  (needs numpy + Pillow)."""
import numpy as np
from PIL import Image, ImageFilter

W, H, S = 520, 330, 2          # logical size, supersample = device scale
PW, PH = W * S, H * S

def sd_round_rect(px, py, hx, hy, r):
    tl, tr, br, bl = r
    rad = np.where(px < 0, np.where(py < 0, tl, bl), np.where(py < 0, tr, br))
    rad = np.minimum(rad, min(hx, hy))
    qx = np.abs(px) - hx + rad
    qy = np.abs(py) - hy + rad
    return np.minimum(np.maximum(qx, qy), 0) + np.hypot(np.maximum(qx, 0), np.maximum(qy, 0)) - rad

def coverage(d): return np.clip(0.5 - d, 0, 1)
def smoothstep(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1); return t * t * (3 - 2 * t)

def backdrop():
    yy, xx = np.mgrid[0:PH, 0:PW].astype(np.float32)
    u, v = xx / PW, yy / PH
    img = np.zeros((PH, PW, 3), np.float32)
    for (cx, cy, col, rad) in [(.15,.2,(1.0,.35,.55),.45),(.8,.15,(.25,.55,1.0),.5),(.55,.85,(.4,1.0,.6),.5),(.9,.8,(1.0,.8,.3),.4)]:
        w = np.exp(-(((u-cx)**2+(v-cy)**2)/(rad*rad)) * 3)
        img += w[..., None] * np.array(col, np.float32)
    img = np.clip(img * 0.8 + 0.05, 0, 1)
    # a few hard-edged shapes so blur is visible
    img[int(PH*.25):int(PH*.32), int(PW*.05):int(PW*.95)] = (0.95, 0.95, 1.0)
    return img

def blur(img, radius_px):
    im = Image.fromarray((img * 255).astype(np.uint8))
    return np.asarray(im.filter(ImageFilter.GaussianBlur(radius_px * S / 2))).astype(np.float32) / 255

def draw_rect(canvas, bg_blur, x, y, w, h, radii, fillA, fillB=None, grad=(0, 1), border_w=0, border=(1,1,1,0),
              shadow_blur=0, shadow=(0,0,0,0), shadow_off=(0, 0), rim=0.0, glass=False, sat=1.0, alpha=1.0):
    x, y, w, h = x*S, y*S, w*S, h*S
    radii = [r*S for r in radii]; border_w *= S; shadow_blur *= S; shadow_off = (shadow_off[0]*S, shadow_off[1]*S)
    fillB = fillB or fillA
    yy, xx = np.mgrid[0:PH, 0:PW].astype(np.float32)
    px, py = xx + 0.5 - (x + w/2), yy + 0.5 - (y + h/2)
    hx, hy = w/2, h/2
    d = sd_round_rect(px, py, hx, hy, radii)
    cov = coverage(d)
    shadowA = 0
    if shadow_blur > 0:
        ds = sd_round_rect(px - shadow_off[0], py - shadow_off[1], hx, hy, radii)
        shadowA = (1 - smoothstep(-0.5*shadow_blur, shadow_blur, ds)) * smoothstep(-0.5, 0.5, d) * shadow[3]
    g = np.array(grad, np.float32)
    ext = abs(g[0])*hx + abs(g[1])*hy + 1e-4
    t = np.clip(0.5 + (g[0]*px + g[1]*py) / (2*ext), 0, 1)[..., None]
    fa = np.array([*(np.array(fillA[:3])*fillA[3]), fillA[3]], np.float32)
    fb = np.array([*(np.array(fillB[:3])*fillB[3]), fillB[3]], np.float32)
    fill = fa + (fb - fa) * t
    col = fill
    if glass:
        bg = bg_blur
        lum = (bg * np.array([.2126, .7152, .0722], np.float32)).sum(-1, keepdims=True)
        bg = lum + (bg - lum) * sat
        col = np.concatenate([bg, np.ones_like(bg[..., :1])], -1) * (1 - fill[..., 3:4]) + fill
    if rim > 0:
        e = 0.5
        nx = sd_round_rect(px + e, py, hx, hy, radii) - sd_round_rect(px - e, py, hx, hy, radii)
        ny = sd_round_rect(px, py + e, hx, hy, radii) - sd_round_rect(px, py - e, hx, hy, radii)
        ln = np.maximum(np.hypot(nx, ny), 1e-4); nx, ny = nx/ln, ny/ln
        L = np.array([-0.6, -0.8]); L = L / np.hypot(*L)
        lit = 0.5 + 0.5 * (nx*L[0] + ny*L[1])
        band = smoothstep(-1.6*S, -0.3*S, d) * (1 - smoothstep(-0.5, 0.5, d))
        a = np.clip(rim * 0.5 * band * (0.3 + 0.7 * lit), 0, 1)[..., None]
        col = col * (1 - a) + a
    if border_w > 0:
        bd = np.abs(d + border_w*0.5) - border_w*0.5
        ba = (coverage(bd) * border[3])[..., None]
        col = col * (1 - ba) + np.concatenate([np.array(border[:3]) * ba, ba], -1)
    col = col * cov[..., None]
    if shadow_blur > 0:
        sh = np.concatenate([np.array(shadow[:3]) * shadowA[..., None], shadowA[..., None]], -1)
        col = col + sh * (1 - col[..., 3:4])
    col *= alpha
    out = canvas * (1 - col[..., 3:4]) + col[..., :3]     # premultiplied over
    return out

if __name__ == "__main__":
    bd = backdrop()
    bl = blur(bd, 12)                       # "blur 12px" (Glisse)
    img = bd.copy()
    white = lambda a: (1, 1, 1, a)
    # window: Frost material
    img = draw_rect(img, bl, 24, 20, 472, 290, (14,)*4, white(0.20), white(0.12), grad=(0.3, 1), border_w=1, border=white(0.38),
                    shadow_blur=28, shadow=(0.05, 0.08, 0.2, 0.30), shadow_off=(0, 10), rim=1.0, glass=True, sat=1.1)
    # sidebar item (selected) and hover
    img = draw_rect(img, bl, 36, 40, 130, 30, (7,)*4, white(0.26), white(0.16), border_w=1, border=white(0.30), rim=1.0, glass=True)
    img = draw_rect(img, bl, 36, 76, 130, 30, (7,)*4, white(0.07), border_w=0, glass=False)
    # raised row card, button, switch off/on (rounded corners only, no pills)
    img = draw_rect(img, bl, 182, 40, 296, 52, (9,)*4, white(0.16), white(0.10), border_w=1, border=white(0.26), rim=0.8, glass=True)
    img = draw_rect(img, bl, 182, 100, 90, 30, (7,)*4, white(0.24), white(0.14), border_w=1, border=white(0.34), rim=1.0, glass=True,
                    shadow_blur=10, shadow=(0, 0, 0, 0.18), shadow_off=(0, 3))
    img = draw_rect(img, bl, 420, 56, 38, 20, (6,)*4, (0.17, 0.32, 0.98, 0.95), (0.17, 0.32, 0.98, 0.95), border_w=1, border=white(0.30))
    img = draw_rect(img, bl, 441, 59, 14, 14, (4,)*4, (1, 1, 1, 1))
    img = draw_rect(img, bl, 420, 112, 38, 20, (6,)*4, white(0.20), border_w=1, border=white(0.34), glass=True)
    img = draw_rect(img, bl, 423, 115, 14, 14, (4,)*4, (1, 1, 1, 0.95))
    # tiny radius stress: 1px border on a 2px-radius rect and uneven radii
    img = draw_rect(img, bl, 182, 148, 140, 40, (14, 4, 14, 4), white(0.2), border_w=1, border=white(0.4), rim=1.0, glass=True)
    out = Image.fromarray((np.clip(img, 0, 1) * 255).astype(np.uint8))
    out.save("frost_glass_preview.png")
    Image.fromarray((np.clip(bd, 0, 1) * 255).astype(np.uint8)).save("backdrop_unblurred.png")
    print("ok", out.size)
