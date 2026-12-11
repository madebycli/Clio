---
name: clio-design
description: Use for anything visible in Clio - layouts, the navigation dock and its styles, the modern chapter dock, settings screens, colours, sizes, animation, screenshots, "how it looks", design reviews and UI bugs. The Clio design rules and how to verify a screen.
---

# Clio design rules

Clio's UI is built with Android Views and Material 3 components on upstream Futon's theme. Upstream's design tokens
(colours, type, spacing, shapes) are described in `DESIGN.md`. Clio adds its own components on top and keeps them
consistent with that base.

## Seeing comes first

- Decide about UI from what you see: the render PNGs of CI (skill `clio-ci`), the reference renders, or screenshots
  from the user. A layout file or a measured test does not show whether the result looks right.
- Before a change, look at the current state. After the change, look again at every style, option and state the
  change touches, in light and dark, and compare with the reference (`test/dock-render-v106` for the Floating style).
- Describe what you see in the report, with the image path, instead of "should look fine".
- If a state cannot be rendered yet, extend `.github/ci/dock-render.sh` so it can.

## Principles

- **The user's familiar screen stays unless they choose otherwise.** New options default to the current look. A
  new visual feature that replaces something familiar is off by default and switched on in Settings (the modern
  chapter dock is the example).
- **Every option is visible where it is set.** Appearance options live under Settings > Appearance > <area>. When the
  option changes something on another screen, the settings page shows a live preview of it (Navigation bar settings).
- **Styles are complete and independent.** Each dock style stores its own values. Clio's options belong to the
  Floating style; Cushion, Merged and Classic keep upstream's look. An option never changes a style it does not
  belong to.
- **Content does not move the frame.** A label, badge or selection must not change the size of the bar or the pill
  that holds it. Things grow inside their container (the label capsule in the Floating bar).
- **Motion connects states.** Changes of size, position and shape animate with `FastOutSlowInInterpolator`, and
  interrupted animations continue from where they are. Nothing jumps.
- **Floating elements stay clear of system bars** with window insets, and keep consistent margins in right-to-left
  layouts.
- **Sizes come from tokens.** Dimensions in dp from `res/values/dimens.xml` or the component, colours from theme
  attributes (`?attr/colorPrimary`, `colorSurfaceContainer*`), never hard-coded colours in Kotlin. AMOLED and dynamic
  colour must keep working.
- **Touch targets are at least 48 dp**, also when the visible part is smaller.

## Copying a reference

When the task says to copy Kototoro (or another app), the reference wins over these principles for that component:
same values, curves and timings, rebuilt with Views if the source is Compose. Record the source in the file header
(skill `clio-upstream`). Without such a task, Clio's rules apply and a reference is inspiration only.

## Where the components are

- Navigation dock: `core/ui/widgets/SlidingBottomNavigationView.kt` and `core/ui/widgets/Dock*.kt`, styles in
  `core/prefs/DockStyle.kt`, settings and preview in `settings/nav/`.
- Main screen: `main/ui/`, layout `res/layout/activity_main.xml`.
- Modern chapter dock: `details/ui/pager/DetailsPillDock.kt`, sheet `res/layout/sheet_chapters_pages.xml`.
