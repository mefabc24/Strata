# Sandbox assets

Run `./gradlew :sandbox:run --args="--ui"` and press 1 through 6 for
75%, 100%, 125%, 150%, 175% and 200%. Scroll the lower panel. Both comparison
rows use Roboto Regular from the same file. The frame and crystal are drawn
procedurally. Roboto Regular is distributed under the Apache License in
[`fonts/LICENSE.txt`](src/main/placeholder-assets/fonts/LICENSE.txt).

Edit terrain artwork in `src/main/assets-src/tiles/`, then regenerate its
committed runtime atlas with:

```text
./gradlew :sandbox:packTextures
```

Generated metadata and page PNGs live in `src/main/resources/atlas/`. Use
`:sandbox:cleanPackedTextures` to remove only the generated `tiles` atlas files.
The separate `sandbox.atlas` remains a small hand-written object/entity demo.

## Placeholders and local artwork

A fresh checkout runs without additional files. Every individual image and sound
that the registrations in
`src/main/kotlin/com/mefabc24/sandbox/registration/` refer to has a simple
placeholder in `src/main/placeholder-assets/`. The image and sound placeholders were made for
this repository, contain no third-party material, and can be redistributed with
it.

To use other artwork, copy it to the same relative path in `src/main/resources/`,
for example `src/main/resources/objects/oak.png`. Such a file replaces its
placeholder. Git ignores this directory, so artwork without redistribution
rights stays local. Keep the dimensions of the placeholder, at least for sprite
sheets, because the registrations define their frame sizes.

A new registration needs a placeholder as well. `SandboxAssetsTest` reports
missing ones even if local artwork exists.
