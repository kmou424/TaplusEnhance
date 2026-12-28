Adapted from HyperHalo (sednami/HyperHalo), GPL-3.0. Original files: app/src/main/java/com/hyperhalo/{core,overlay}. Source supplied in HyperHalo-main. Taplus adaptations: namespace, host settings, local routing, touch and presentation. License: src/main/resources/META-INF/licenses/HyperHalo-GPL-3.0.txt.

Additional sources: ui/BuiltInRuleIcons.kt (rounded and utility icons), core/QrCodeDecoder.kt (bitmap QR decoding) and core/HyperFreeformLauncher.kt (MIUI launch options).

HaloDock.kt ports the dock and pinned slots, window and slot animations, hover selection, auto-scroll and lifted card views from overlay/PortalOverlayController.kt. Taplus supplies bitmap items asynchronously and retains its pointer and drop handlers. GlowHaloView.kt is from overlay/GlowHaloView.kt.

The drag backdrop is a translucent, non-touchable window. The lifted text and image cards use the reference GlowHaloView perimeter effect; no circular MGL orb is used for the card flow.
