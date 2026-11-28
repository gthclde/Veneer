# Logo

![The logo and the three alternatives](options.png)

- **`veneer-logo.svg`** is the logo: a play triangle made of three stacked layers (plies of
  veneer). The top layer is the brand neon `#39FF14`; the two below have 62 % and 34 % of it.
  The background is `#0B0F0D`.
- **`alternatives/`** holds the three other marks from the same round, kept for reference:
  `v.svg` (a "V" of two bands), `v-with-play.svg` (the "V" with a small play triangle) and
  `stack.svg` (three play triangles, one over the other).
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

Every mark is centred by its smallest enclosing circle: the outermost corners are equally far
from a round icon's edge. That circle has the radius 29.5 on the 108-unit canvas of Android's
adaptive icons, inside the safe zone (radius 33). Centring by the bounding box, as in the
first draft, puts a triangle visibly off centre.
