#!/usr/bin/env python3
"""Draws Veneer's logo and the alternatives that were considered.

Writes, next to this file: veneer-logo.svg (the logo), alternatives/*.svg and options.svg (all
four side by side), and the launcher icon's vector drawable in the app. Needs the "shapely"
package. Run it from anywhere: python3 docs/logo/generate.py

How the marks are built, so that they sit right in a round icon:
- Shapes whose centres agree. The play triangles are equilateral: centroid, the centre of the
  circle around it and the centre of the circle inside it are one point, so "centred" has one
  meaning. The "V" is mirror-symmetric, so its axis is the icon's axis.
- Centred by visual weight, not by the bounding box. A box around a triangle has its middle
  far from the triangle's weight; dim parts weigh less than bright ones.
- A pointed end has to reach further than a flat one to look equally close to the edge
  (overshoot), so the "V" sits a little below the middle of its box.
- An even rhythm: slices of equal thickness, equal gaps.
See README.md for what that means for each mark.
"""
import math
from pathlib import Path

import shapely
from shapely import affinity
from shapely.geometry import Polygon
from shapely.ops import unary_union

NEON = "#39FF14"
BACKGROUND = "#0B0F0D"
SIZE = 108            # the adaptive icon's canvas; launchers show the inner 72
CENTRE = SIZE / 2
MARK_RADIUS = 29.5    # the adaptive icon's safe zone has the radius 33
HERE = Path(__file__).resolve().parent
DRAWABLE = HERE.parents[1] / "app/src/main/res/drawable/ic_launcher_foreground.xml"


def rounded(points, radius):
    return Polygon(points).buffer(radius, quad_segs=12)


def play_triangle(left, top, height):
    """Corners of an equilateral triangle pointing right."""
    return [(left, top), (left, top + height), (left + height * math.sqrt(3) / 2, top + height / 2)]


def layers():
    """The logo: a play triangle cut into three plies of equal thickness, parallel to its upper edge."""
    corner = 4.5
    corners = play_triangle(41, 31, 46)
    body = rounded(corners, corner)
    ex, ey = corners[2][0] - corners[0][0], corners[2][1] - corners[0][1]
    length = math.hypot(ex, ey)
    normal, along = (-ey / length, ex / length), (ex / length, ey / length)
    across = lambda p: p[0] * normal[0] + p[1] * normal[1]
    low, high = across(corners[0]) - corner, across(corners[1]) + corner
    gap = 3.4
    ply = (high - low - 2 * gap) / 3
    parts = []
    for i, alpha in enumerate((1.0, 0.62, 0.34)):
        a = low + i * (ply + gap) if i > 0 else low - 50
        b = low + i * (ply + gap) + ply if i < 2 else high + 50
        strip = Polygon([(normal[0] * c + along[0] * s, normal[1] * c + along[1] * s)
                         for c, s in ((a, -300), (a, 300), (b, 300), (b, -300))])
        parts.append((body.intersection(strip), alpha))
    return parts


def v_fold(height, width, ratio):
    """
    A "V" folded from one strip: a mirror-symmetric outline, the left half bright and the right
    half dimmer, like a strip of veneer lit from the left. [ratio] is the width of the whole
    "V" over its height (1.15 would be an equilateral outline).
    """
    top, bottom = 30, 30 + height
    spread = (ratio * height - width) / 2                   # the arms' middles at the top: 54 -+ spread
    notch = top + height * (spread - width / 2) / (spread + width / 2)   # keeps the arms' edges parallel
    outline = Polygon([(54 - spread - width / 2, top), (54 - spread + width / 2, top), (54, notch),
                       (54 + spread - width / 2, top), (54 + spread + width / 2, top), (54, bottom)])
    outline = outline.buffer(-1.6).buffer(1.6, quad_segs=12)   # rounds the outer corners
    return [(outline.intersection(shapely.box(54, 0, 200, 200)), 0.55),
            (outline.intersection(shapely.box(-100, 0, 54, 200)), 1.0)]


def v_with_play():
    """The folded "V", wider and slimmer, with a play triangle at the top of its notch."""
    arms = v_fold(50, 10, 1.3)
    both = unary_union([shape for shape, _ in arms])
    # The triangle's top is level with the V's; sideways it goes where it is farthest from both arms.
    best = max((rounded(play_triangle(54 + dx / 10, 32, 14), 2) for dx in range(-200, 41)), key=lambda t: t.distance(both))
    return arms + [(best, 1.0)]


def stack():
    """Three play triangles straight behind one another; the ones behind are dimmer."""
    shapes = [(rounded(play_triangle(43 + (i - 1) * 8, 34, 40), 4), alpha) for i, alpha in enumerate((0.3, 0.6, 1.0))]
    parts = []
    for i, (shape, alpha) in enumerate(shapes):
        for above, _ in shapes[i + 1:]:
            shape = shape.difference(above.buffer(3))
        parts.append((shape, alpha))
    return parts


def whole(parts):
    return unary_union([shape for shape, _ in parts])


def circle_centre(shape):
    """The centre of the smallest circle around the shape."""
    centre = shapely.minimum_bounding_circle(shape).centroid
    return centre.x, centre.y


def box_centre(shape):
    left, top, right, bottom = shape.bounds
    return (left + right) / 2, (top + bottom) / 2


def weight_centre(parts):
    """The centre of visual weight: every part counts by its area times its brightness."""
    total = sum(shape.area * alpha for shape, alpha in parts)
    return (sum(shape.centroid.x * shape.area * alpha for shape, alpha in parts) / total,
            sum(shape.centroid.y * shape.area * alpha for shape, alpha in parts) / total)


def between(a, b, share):
    return a[0] + (b[0] - a[0]) * share, a[1] + (b[1] - a[1]) * share


def v_centre(arms):
    """
    On the V's axis; in height a third of the way from the middle of its box towards the centre
    of the circle around it, because the pointed tip has to reach further down than the flat
    top reaches up (overshoot).
    """
    outline = whole(arms)
    return 54, between(box_centre(outline), circle_centre(outline), 0.35)[1]


def centred(parts, centre, radius=MARK_RADIUS):
    """Moves [centre] to the icon's centre and scales the mark so that its farthest point is [radius] from there."""
    outline = whole(parts)
    cx, cy = centre
    farthest = max(math.hypot(x - cx, y - cy) for polygon in getattr(outline, "geoms", [outline]) for x, y in polygon.exterior.coords)
    scale = radius / farthest
    placed = []
    for shape, alpha in parts:
        shape = affinity.translate(shape, CENTRE - cx, CENTRE - cy)
        placed.append((affinity.scale(shape, scale, scale, origin=(CENTRE, CENTRE)), alpha))
    return placed


def path_data(shape):
    polygons = shape.geoms if shape.geom_type == "MultiPolygon" else [shape]
    rings = []
    for polygon in polygons:
        for ring in (polygon.exterior, *polygon.interiors):
            points = list(ring.coords)[:-1]
            rings.append("M" + " L".join(f"{x:.2f},{y:.2f}" for x, y in points) + " Z")
    return " ".join(rings)


def svg_mark(parts):
    return "".join(f'<path d="{path_data(shape)}" fill="{NEON}" fill-rule="evenodd" opacity="{alpha}"/>' for shape, alpha in parts)


def svg_icon(parts):
    return (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="18 18 72 72" width="512" height="512">'
            f'<rect x="18" y="18" width="72" height="72" fill="{BACKGROUND}"/>{svg_mark(parts)}</svg>\n')


def svg_options(marks):
    cells = ""
    for i, (title, parts) in enumerate(marks):
        x = 16 + i * 104
        cells += (f'<text x="{x}" y="14" font-family="sans-serif" font-size="6" fill="#e6ebe7">{i + 1} · {title}</text>'
                  f'<svg x="{x}" y="20" width="88" height="88" viewBox="18 18 72 72">'
                  f'<circle cx="54" cy="54" r="36" fill="{BACKGROUND}"/>{svg_mark(parts)}</svg>')
    return (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {16 + len(marks) * 104} 120" width="{(16 + len(marks) * 104) * 4}" height="480">'
            f'<rect width="100%" height="100%" fill="#1c1f1e"/>{cells}</svg>\n')


def drawable(parts):
    paths = "".join(
        f'    <path\n        android:fillColor="{NEON}"\n        android:fillAlpha="{alpha}"\n'
        f'        android:fillType="evenOdd"\n        android:pathData="{path_data(shape)}" />\n'
        for shape, alpha in parts)
    return ('<?xml version="1.0" encoding="utf-8"?>\n'
            "<!-- Veneer's logo: a play triangle made of three stacked layers (plies of veneer), the top one\n"
            "     in the full brand neon. Also the monochrome layer for themed icons: the layers differ only\n"
            "     in alpha. Written by docs/logo/generate.py; the mark is centred by its enclosing circle. -->\n"
            '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            f'    android:width="{SIZE}dp"\n    android:height="{SIZE}dp"\n'
            f'    android:viewportWidth="{SIZE}"\n    android:viewportHeight="{SIZE}">\n{paths}</vector>\n')


def main():
    plies = layers()
    logo = centred(plies, circle_centre(whole(plies)))
    v = v_fold(46, 14, 1.1547)
    v_play = v_with_play()
    stacked = stack()
    alternatives = {
        "v": ("V", centred(v, v_centre(v))),
        "v-with-play": ("V with play", centred(v_play, v_centre(v_play[:2]))),
        # Halfway between the front triangle's centre and the centre of weight of all three.
        "stack": ("Stack", centred(stacked, between(circle_centre(stacked[-1][0]), weight_centre(stacked), 0.5), radius=30)),
    }
    (HERE / "veneer-logo.svg").write_text(svg_icon(logo))
    (HERE / "alternatives").mkdir(exist_ok=True)
    for name, (_, parts) in alternatives.items():
        (HERE / "alternatives" / f"{name}.svg").write_text(svg_icon(parts))
    (HERE / "options.svg").write_text(svg_options([("Layers (the logo)", logo)] + list(alternatives.values())))
    DRAWABLE.write_text(drawable(logo))


if __name__ == "__main__":
    main()
