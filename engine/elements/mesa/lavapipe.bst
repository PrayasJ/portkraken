kind: manual

description: |
  Lavapipe: Mesa 26.3.3's software Vulkan driver (llvmpipe + lavapipe) built
  as an Android aarch64 Vulkan HAL module (libvulkan_lvp.so and vulkan.lvp.so,
  exporting HMI) with static LLVM 20.1.8 and static libdrm. Used by cloud
  device-smoke CI; not part of runtime.bst (Amphora's release runtime uses
  Turnip only, D4).

depends:
- filename: sdk/toolchain.bst
  type: build
- filename: mesa/glslang.bst
  type: build
- filename: libs/llvm.bst
  type: build
- filename: libs/libdrm.bst
  type: build
  config:
    location: /opt/android-sysroot

sources:
- kind: tar
  url: mesa:mesa-26.3.3.tar.xz
  ref: 36d5dd6f96244ceb3ab27e93cd20da63c8c57800151d032955d4d7adc81df025
- kind: patch
  path: elements/mesa/patches-lvp/lavapipe-anb-alias-layout.patch
- kind: patch
  path: elements/mesa/patches-lvp/llvmpipe-dmabuf-tail-pad.patch
- kind: local
  path: scripts/lavapipe.sh
  directory: .bst/scripts

environment:
  TARGET_TRIPLE: "%{target-triple}"
  ANDROID_NDK_HOME: "%{ndk-root}"
  LVP_PREFIX: /opt/lavapipe
  INSTALL_ROOT: "%{install-root}"
  JOBS: "%{max-jobs}"
  MESA_VERSION: 26.3.3

environment-nocache:
- JOBS

config:
  build-commands:
  - bash .bst/scripts/lavapipe.sh build
  install-commands:
  - bash .bst/scripts/lavapipe.sh install
  strip-commands: []
