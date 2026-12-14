# One UI design reference for OneDataMonitor

Values below are measurements and design facts taken from Samsung's own apps and from a public
One UI style reference app (Alpish08/Good-Utilities, proprietary license). No source code, assets,
icons or names are copied from it. Everything here is a number or a behaviour to implement ourselves.

## Palette

| token | light | dark |
|---|---|---|
| background | #F4F4F7 | #010102 |
| card | #FFFFFF @86% over background (≈#FCFCFD) | #1D1D21 @80% over background (≈#1A1A1E) |
| text | #111114 | #FAFAFC |
| textSecondary | #79797D | #9B9BA0 |
| accent | #3679FD | #3679FD |
| onAccent | #FFFFFF | #FFFFFF |
| accentContainer | #E1EAFF | #16264A |
| tonal | #E7E7EA | #2A2A2D |
| divider | #14000008 | #1AFFFFFF |
| switchOff | #C4C4C8 | #5A5A5E |
| sliderTrack | #D3D3D6 | #5F5F61 |
| error | #E5383B | #FF5A5F |
| success | #3BB54A | #4CD964 |
| popup | #FFFFFF | #262626 |

Samsung blue = #3679FD.

## Dimensions

- Card radius 26dp, card horizontal margin 10dp, gap between cards 20dp
- Row padding 18dp, row highlight inset 5dp, toolbar height 64dp, icon-row divider 62dp
- List row: min height 56dp; title 15.5sp SemiBold, line height 20sp; summary 13sp, line height 17sp,
  2dp above; 12dp before the trailing control; 16dp before leading media
- Card divider: 1dp, inset 16dp start and end
- Switch: 32x20dp, thumb inset 2dp, track colour animates over 200ms
- Pill button: height 44dp, horizontal padding 22dp, label 15sp SemiBold; tonal variant uses `tonal`
- Chip: height 36dp, horizontal padding 16dp, label 14sp SemiBold, colour animates 220ms
- Segmented control: height 42dp, circle shape, 3dp inner padding, selected pill is white 12% (dark) / black 8% (light)
- Radio dot: 20dp, ring 1.3dp (1.6dp selected), inner dot 11dp, ring colour animates 180ms
- Dialog: 12dp margins, corner 28dp, title 19sp Bold, horizontal padding 24dp, buttons 40dp tall,
  a lone button is 50% width, 1dp divider between two buttons
- Empty state: 84dp circle in accentContainer with a 40dp icon, title 20sp Bold, summary 15sp,
  buttons max 250dp wide with 10dp gaps
- Page title: 35sp ExtraBold, line height 41sp, collapses to a scale of 21/35

## Motion

- Large title stays centred, drifts up slightly and fades out over the first ~45% of the scroll fold.
- The small title fades in beside the back arrow between 50% and 85% of the fold.
- Nothing slides sideways and nothing resizes during that transition.
- Press feedback is not a Material ripple: the pressed area softly fills with a translucent tint and fades back.
- In landscape the status bar is hidden and the title bar is compact.

## Icon colours for top-level settings rows

Red #F0544C, Orange #F5822A, Green #4CB848, Teal #22B0A8, Blue #3679FD, Purple #7B5CF5,
Pink #EC4F86, Yellow #F2A922, Gray #8A8A90.

## Typography

Samsung's system font is "SamsungOne" (device family name `sec`). Use it when available and fall back to
Roboto on other devices; keep the sizes and weights above.
