kind: manual

description: |
  Mesa WGL (desktop OpenGL over Vulkan via Zink) built as Windows PE DLLs
  (opengl32.dll + libgallium_wgl.dll) for 32-bit x86 (WoW64) and ARM64EC,
  from the same Mesa 26.3.3 tarball as Turnip.

  At runtime Zink loads vulkan-1.dll dynamically, routing desktop OpenGL and
  WineD3D through winevulkan and wineandroid.drv's AHB swapchain directly to
  Turnip without Android system EGL/GLES.

  The artifact is /opt/mesa-wgl/lib/wine/mesa-wgl/{aarch64,i386}-windows.

depends:
- filename: sdk/toolchain.bst
  type: build

sources:
- kind: tar
  url: mesa:mesa-26.3.3.tar.xz
  ref: 36d5dd6f96244ceb3ab27e93cd20da63c8c57800151d032955d4d7adc81df025
- kind: patch
  path: elements/mesa/patches-wgl/detect-arch-mingw-arm64ec.patch
- kind: patch
  path: elements/mesa/patches-wgl/wgl-prefer-rgba8-for-android-swapchain.patch
# Again as files: their hash goes into the runtime's name (scripts/runtime.sh).
- kind: local
  path: elements/mesa/patches-wgl
  directory: .bst/patches
- kind: local
  path: scripts/mesa-wgl.sh
  directory: .bst/scripts

environment:
  LLVM_MINGW_ROOT: /opt/llvm-mingw
  WGL_PREFIX: /opt/mesa-wgl
  INSTALL_ROOT: "%{install-root}"
  JOBS: "%{max-jobs}"
  # Checked against the source's VERSION file and kept equal to mesa/turnip.bst.
  MESA_VERSION: 26.3.3

environment-nocache:
- JOBS

config:
  build-commands:
  - bash .bst/scripts/mesa-wgl.sh build
  install-commands:
  - bash .bst/scripts/mesa-wgl.sh install
  strip-commands: []
