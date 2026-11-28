# Logo

![The logo and the three alternatives](options.png)

- **`veneer-logo.svg`** is the logo: a play triangle made of three stacked layers (plies of
  veneer) of equal thickness. The top layer is the brand neon `#39FF14`; the two below have
  62 % and 34 % of it. The background is `#0B0F0D`.
- **`alternatives/`** holds the three other marks from the same round, kept for reference:
  `v.svg` (a "V" folded from one strip, the right half dimmer), `v-with-play.svg` (that "V",
  wider and slimmer, with a play triangle in its notch) and `stack.svg` (three play triangles
  straight behind one another).
- **`options.svg`** and **`options.png`** show all four side by side on a round mask.

## How they are made

`generate.py` draws all of them and writes the launcher icon's vector drawable
(`app/src/main/res/drawable/ic_launcher_foreground.xml`). It needs Python with the `shapely`
package:

```bash
python3 docs/logo/generate.py
```

`options.png` is a picture of `options.svg` and is not written by the script; make it again
with any SVG renderer after a change.

## Why they sit right in a round icon

Sizes are on the 108-unit canvas of Android's adaptive icons (safe zone: radius 33).

- **Shapes whose centres agree.** The play triangles are equilateral. For that triangle the
  centroid, the centre of the circle around it and the centre of the circle inside it are one
  point, so "centred" has one meaning. The "V" is mirror-symmetric, so its axis is the icon's
  axis. (The first "V" was two overlapping bands and never looked centred.)
- **Centred by visual weight, not by the bounding box.** The middle of a box around a triangle
  is far from the triangle's weight: centred that way, the first draft of the logo sat left of
  the centre. Dim parts weigh less than bright ones.
- **A pointed end reaches further than a flat one** (overshoot in type design). The "V" sits a
  little below the middle of its box, or its tip looks too far from the edge.
- **An even rhythm.** The logo's three layers have the same thickness and the same gaps. With
  a thicker top layer (40 % of the height, 61 % of the area) the top looked far too heavy.

For each mark:

- **The logo** is centred by the circle around it (radius 29.5): its three corners are equally
  far from a round icon's edge.
- **The "V" marks** are centred on their axis; in height a third of the way from the middle of
  their box to the centre of the circle around them.
- **The stack** is centred halfway between its front triangle's centre and the centre of
  weight of all three (area times brightness): the triangles behind read as a shadow, but
  they still pull a little.

Read for this: [Formulas for optical adjustments](https://bjango.com/articles/opticaladjustments/)
(Bjango), [Why great designers break alignment rules](https://blog.icons8.com/articles/why-great-designers-break-alignment-rules/)
(Icons8), [Grids and key shapes](https://blog.streamlinehq.com/grids-and-keyshapes)
(Streamline) and [GitLab's iconography guide](https://design.gitlab.com/product-foundations/iconography).
They agree that the numbers are a start and the eye decides.
