#!/usr/bin/env python3
"""Draws Veneer's logo and the alternatives that were considered.

Writes, next to this file: veneer-logo.svg (the logo), alternatives/*.svg and options.svg (all
four side by side), and the launcher icon's vector drawable in the app. Needs the "shapely"
package. Run it from anywhere: python3 docs/logo/generate.py

A mark is centred the way the eye reads it, and then scaled so that its farthest point is
MARK_RADIUS from the icon's centre:
- the logo by the smallest circle around it: its three corners are equally far from a round
  icon's edge;
- the two "V" marks by their bounding box: the same space above the top edge as below the tip
  (a circle around a "V" leaves it hanging low);
- the stack by the circle around its front triangle: the triangles behind read as its shadow,
  so the front one has to sit in the middle. Those dim corners may reach SAFE_RADIUS, or the
  front triangle would come out small.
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
SAFE_RADIUS = 32.5    # for marks whose farthest points are only dim "shadow" corners
HERE = Path(__file__).resolve().parent
DRAWABLE = HERE.parents[1] / "app/src/main/res/drawable/ic_launcher_foreground.xml"


def rounded(points, radius):
    return Polygon(points).buffer(radius, quad_segs=12)


def layers():
    """The logo: a play triangle cut into three plies parallel to its upper edge."""
    corners = [(41, 31), (41, 77), (80, 54)]
    body = rounded(corners, 4.5)
    ex, ey = corners[2][0] - corners[0][0], corners[2][1] - corners[0][1]
    length = math.hypot(ex, ey)
    normal, along = (-ey / length, ex / length), (ex / length, ey / length)
    across = lambda p: p[0] * normal[0] + p[1] * normal[1]
    low, high = across(corners[0]) - 4.5, across(corners[1]) + 4.5
    gap = 3.4
    edges = [low - 50, low + (high - low) * 0.40, low + (high - low) * 0.69, high + 50]
    parts = []
    for i, alpha in enumerate((1.0, 0.62, 0.34)):
        a = edges[i] + (gap / 2 if i > 0 else 0)
        b = edges[i + 1] - (gap / 2 if i < 2 else 0)
        strip = Polygon([(normal[0] * c + along[0] * s, normal[1] * c + along[1] * s)
                         for c, s in ((a, -300), (a, 300), (b, 300), (b, -300))])
        parts.append((body.intersection(strip), alpha))
    return parts


def band(x_top, x_bottom, y_top, y_bottom, width):
    half = width / 2
    return rounded([(x_top - half, y_top), (x_top + half, y_top), (x_bottom + half, y_bottom), (x_bottom - half, y_bottom)], 1.5)


def v_mark(y_top, y_bottom, spread, width):
    """A "V" of two bands; the left one lies on top, the right one is dimmer."""
    left = band(54 - spread, 54, y_top, y_bottom, width)
    right = band(54 + spread, 54, y_top, y_bottom, width)
    return [(right.difference(left.buffer(2.5)), 0.5), (left, 1.0)]


def v_with_play():
    parts = v_mark(30, 80, 24, 11)
    return parts + [(rounded([(49, 31), (49, 47), (62, 39)], 2), 1.0)]


def stack():
    """Three play triangles, one over the other."""
    parts, shapes = [], []
    for i, alpha in enumerate((0.3, 0.6, 1.0)):
        dx, dy = (i - 1) * 8, (i - 1) * 5
        shapes.append((rounded([(43 + dx, 35 + dy), (43 + dx, 73 + dy), (75 + dx, 54 + dy)], 4), alpha))
    for i, (shape, alpha) in enumerate(shapes):
        for above, _ in shapes[i + 1:]:
            shape = shape.difference(above.buffer(3))
        parts.append((shape, alpha))
    return parts


def circle_centre(shape):
    """The centre of the smallest circle around the shape."""
    centre = shapely.minimum_bounding_circle(shape).centroid
    return centre.x, centre.y


def box_centre(shape):
    left, top, right, bottom = shape.bounds
    return (left + right) / 2, (top + bottom) / 2


def centred(parts, centre_of=circle_centre, anchor=None, radius=MARK_RADIUS):
    """
    Moves the mark so that the centre of [anchor] (default: the whole mark) sits in the icon's
    centre, and scales it so that its farthest point is [radius] away from there.
    """
    whole = unary_union([shape for shape, _ in parts])
    cx, cy = centre_of(anchor if anchor is not None else whole)
    farthest = max(math.hypot(x - cx, y - cy) for polygon in getattr(whole, "geoms", [whole]) for x, y in polygon.exterior.coords)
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
    logo = centred(layers())
    stacked = stack()
    alternatives = {
        "v": ("V", centred(v_mark(33, 77, 22, 13), box_centre)),
        "v-with-play": ("V with play", centred(v_with_play(), box_centre)),
        "stack": ("Stack", centred(stacked, anchor=stacked[-1][0], radius=SAFE_RADIUS)),
    }
    (HERE / "veneer-logo.svg").write_text(svg_icon(logo))
    (HERE / "alternatives").mkdir(exist_ok=True)
    for name, (_, parts) in alternatives.items():
        (HERE / "alternatives" / f"{name}.svg").write_text(svg_icon(parts))
    (HERE / "options.svg").write_text(svg_options([("Layers (the logo)", logo)] + list(alternatives.values())))
    DRAWABLE.write_text(drawable(logo))


if __name__ == "__main__":
    main()
