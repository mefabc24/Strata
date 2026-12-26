# Sandbox assets

Edit terrain artwork in `src/main/assets-src/tiles/`, then regenerate its
committed runtime atlas with:

```text
./gradlew :sandbox:packTextures
```

Generated metadata and page PNGs live in `src/main/resources/atlas/`. Use
`:sandbox:cleanPackedTextures` to remove only the generated `tiles` atlas files.
The separate `sandbox.atlas` remains a small hand-written object/entity demo.

Only these atlas files are part of the repository. The individual images and
sounds that the registrations in `src/main/kotlin/com/mefabc24/sandbox/registration/`
refer to are ignored by Git, and the Sandbox does not start without them. Copy
them into `src/main/resources/`.
