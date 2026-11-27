#!/usr/bin/env python3
"""Author original plant/light artwork as geometry masks in profiled P3 pixels."""
import json
import math
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

ROOT = Path(__file__).resolve().parents[1]
SIZE, AA = 1024, 4
OUTPUT = ROOT / "design/assets/app-icon"
WORK = ROOT / ".scratch/app-icon-work"
REFERENCE = ROOT / ".trae/skills/pico-spatial-app-designer/design/design-reference/app-icon/references/style-board.png"


def mask():
    return Image.new("L", (SIZE * AA, SIZE * AA), 0)


def ellipse(bounds, angle=0):
    result = mask()
    ImageDraw.Draw(result).ellipse(tuple(int(value * AA) for value in bounds), fill=255)
    if angle:
        center = ((bounds[0] + bounds[2]) * AA / 2, (bounds[1] + bounds[3]) * AA / 2)
        result = result.rotate(angle, Image.Resampling.BICUBIC, center=center)
    return result.resize((SIZE, SIZE), Image.Resampling.LANCZOS)


def rounded_line(points, width):
    result = mask()
    draw = ImageDraw.Draw(result)
    pixels = [(round(x * AA), round(y * AA)) for x, y in points]
    draw.line(pixels, fill=255, width=round(width * AA), joint="curve")
    radius = width * AA / 2
    for x, y in pixels:
        draw.ellipse((x-radius, y-radius, x+radius, y+radius), fill=255)
    return result.resize((SIZE, SIZE), Image.Resampling.LANCZOS)


def gradient(dark, light, angle=180, bounds=None):
    yy, xx = np.mgrid[0:SIZE, 0:SIZE].astype(np.float32)
    theta = math.radians(angle)
    values = xx * math.sin(theta) - yy * math.cos(theta)
    if bounds is None:
        low, high = values.min(), values.max()
    else:
        left, top, right, bottom = bounds
        corners = [x * math.sin(theta) - y * math.cos(theta)
                   for x in (left, right) for y in (top, bottom)]
        low, high = min(corners), max(corners)
    amount = np.clip((values - low) / max(high-low, 1), 0, 1)
    def linear(rgb):
        value = np.array(rgb, dtype=np.float32) / 255
        return np.where(value <= .04045, value / 12.92, ((value + .055) / 1.055) ** 2.4)
    colors = linear(dark)[None, None, :] * (1-amount[:, :, None]) + linear(light)[None, None, :] * amount[:, :, None]
    encoded = np.where(colors <= .0031308, colors * 12.92, 1.055 * np.power(colors, 1/2.4) - .055)
    return Image.fromarray(np.uint8(np.clip(np.rint(encoded * 255), 0, 255)), "RGB").convert("RGBA")


def shade(canvas, shape, dark, light, angle=180):
    layer = gradient(dark, light, angle, shape.getbbox())
    layer.putalpha(shape)
    return Image.alpha_composite(canvas, layer)


def main():
    OUTPUT.mkdir(parents=True, exist_ok=True)
    WORK.mkdir(parents=True, exist_ok=True)
    board = Image.open(REFERENCE)
    profile = board.info["icc_profile"]
    reference = board.crop((4384, 128, 5408, 1152))
    reference.save(WORK / "R05.png", icc_profile=profile)
    top = reference.getpixel((512, 64))[:3]
    bottom = reference.getpixel((512, 960))[:3]
    yy, xx = np.mgrid[0:SIZE, 0:SIZE].astype(np.float32)
    distance = np.sqrt((xx + .5 - 512)**2 + (yy + .5 - 512)**2)
    circle = Image.fromarray(np.uint8(np.clip(np.rint((513-distance)*127.5), 0, 255)), "L")
    background = gradient(top, bottom, 172, (512, 64, 512, 960))
    background.putalpha(circle)
    foreground = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))

    # Broad, rounded leaf faces with separate seams and recessed overlaps.
    foreground = shade(foreground, rounded_line([(512, 626), (512, 327)], 30), (0, 103, 0), (18, 164, 13))
    leaf_specs = [((270, 380, 493, 483), -28), ((532, 414, 762, 530), 24),
                  ((305, 510, 490, 596), -22), ((529, 543, 706, 621), 24)]
    for bounds, angle in leaf_specs:
        foreground = shade(foreground, ellipse(bounds, angle), (0, 105, 0), (32, 177, 20), 170)
    foreground = shade(foreground, rounded_line([(368, 435), (487, 486), (512, 510)], 6), (14, 91, 10), (36, 126, 24))
    foreground = shade(foreground, rounded_line([(665, 477), (546, 520), (512, 550)], 6), (14, 91, 10), (36, 126, 24))

    # Planter silhouette is a rounded trapezoid, not a sharp polygon.
    body = mask()
    draw = ImageDraw.Draw(body)
    draw.rounded_rectangle((342*AA, 610*AA, 682*AA, 816*AA), radius=34*AA, fill=255)
    body = body.resize((SIZE, SIZE), Image.Resampling.LANCZOS)
    foreground = shade(foreground, body, (128, 52, 25), (229, 132, 69), 166)
    foreground = shade(foreground, ellipse((330, 589, 694, 650)), (174, 73, 37), (247, 158, 83))
    foreground = shade(foreground, ellipse((357, 599, 667, 631)), (53, 41, 25), (83, 68, 43))

    # A rounded gold light route makes the botanical symbol specific to this game.
    route = [(458, 736), (458, 698), (470, 680), (496, 680), (512, 662), (512, 316)]
    foreground = shade(foreground, rounded_line(route, 20), (179, 113, 16), (255, 224, 91))
    foreground = shade(foreground, rounded_line(route, 7), (250, 208, 80), (255, 251, 189))
    foreground = shade(foreground, ellipse((432, 717, 482, 767)), (192, 134, 22), (255, 231, 111))
    foreground = shade(foreground, ellipse((441, 726, 473, 758)), (255, 230, 102), (255, 255, 213))

    # Petals use smooth ellipses; dark seams and local highlights preserve depth.
    center_x, center_y = 512, 278
    for angle in (0, 60, 120, 180, 240, 300):
        radians = math.radians(angle)
        x, y = center_x + math.cos(radians)*68, center_y + math.sin(radians)*68
        shape = ellipse((x-58, y-85, x+58, y+85), 90-angle)
        foreground = shade(foreground, shape, (199, 191, 155), (255, 255, 239), 166)
    foreground = shade(foreground, ellipse((465, 231, 559, 325)), (204, 126, 18), (255, 225, 83), 160)
    foreground = shade(foreground, ellipse((488, 248, 527, 276)), (255, 227, 132), (255, 249, 205))

    alpha = np.array(foreground.getchannel("A"), dtype=np.float32)
    foreground.putalpha(Image.fromarray(np.uint8(np.rint(alpha*np.array(circle,dtype=np.float32)/255)), "L"))
    preview = Image.alpha_composite(background, foreground)
    for name, image in [("icon_bg.png", background), ("icon_fg2.png", foreground), ("icon_preview.png", preview)]:
        image.save(OUTPUT/name, icc_profile=profile)
    # Inspection overlay stays outside the deliverable artwork folder.
    overlay = preview.copy()
    draw = ImageDraw.Draw(overlay)
    for radius in (214.44, 303.27, 348.33):
        draw.ellipse((512-radius,512-radius,512+radius,512+radius),outline=(20,40,30,130),width=1)
    draw.line((512,0,512,1024),fill=(20,40,30,100),width=1)
    draw.line((0,512,1024,512),fill=(20,40,30,100),width=1)
    overlay.save(WORK/"grid-review.png",icc_profile=profile)
    (WORK/"artwork-receipt.json").write_text(json.dumps({
        "method":"4x geometry masks, linear Display P3 shading, encoded-P3 layer composition",
        "style_references":["R05 rounded branch/leaf joins and exact P3 background"],
        "material_references":["A3 smooth opaque face", "P2 layered light faces"],
        "background":{"color_source":"original R05 P3 crop", "dark_anchor":top,"light_anchor":bottom,
                      "gradient_angle_degrees":172,"angle_basis":"estimated gentle lower-right reference gradient",
                      "dark_stop_position":[0.5,0.0625],"light_stop_position":[0.5,0.9375],"interpolation":"linear Display P3"},
        "foreground":{"stem":"R05 green, dark (0,103,0), light (32,177,20)",
                      "planter":"content-led terracotta P3 anchors (128,52,25) to (247,158,83)",
                      "flower":"content-led neutral cream, hue gate ineligible", "light_route":"content-led gold connection cue"},
        "layers":["design/assets/app-icon/icon_bg.png","design/assets/app-icon/icon_fg2.png"],
        "preview":"design/assets/app-icon/icon_preview.png",
        "circle":"pixel-center radius 512, partial coverage limited to 511<r<513",
        "proportion_envelope":"vertical whole-composition envelope; registered center (512,512), outer radius 512, construction radii 214.44/303.27/348.33",
        "visual_review":"pending independent review and actual launcher observation"},indent=2)+"\n")
    print("Created original two-layer P3 plant/light launcher artwork")


if __name__ == "__main__":
    main()
