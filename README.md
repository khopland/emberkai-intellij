# Emberkai Theme

<img src="src/main/resources/META-INF/pluginIcon.svg" alt="Emberkai ember logo" width="64" height="64">

Warm, high-color dark and light themes for IntelliJ-based IDEs, using the
Islands layout. Requires **IntelliJ Platform 2026.1 or newer**.

| Theme | |
| --- | --- |
| **Emberkai Islands** | The dark theme, with a yellow accent. |
| **Emberkai Islands Contrast** | Brighter comments, punctuation, line numbers, and secondary text. |
| **Emberkai Islands Teal**, **Rose**, **Ember** | Other accent colors, with the same syntax colors. |
| **Emberkai Islands Light** | Warm paper backgrounds, a bright orange accent, and its own editor scheme. |
| **Emberkai Islands Light Contrast** | Light with darker syntax colors, comments, and secondary text: all editor text reaches 4.5:1 (WCAG AA). |

Each editor scheme has a **No Italics** version. Buttons, run and stop
controls, badges, diff, console, and file icon colors all come from one palette.

## Preview

Direct IntelliJ IDEA captures, with no mouse pointer. See the
[full screenshot gallery](docs/screenshots/README.md) for more.

| Emberkai Islands | Emberkai Islands Light |
| --- | --- |
| [![Emberkai Islands](docs/screenshots/emberkai-islands.png)](docs/screenshots/emberkai-islands.png) | [![Emberkai Islands Light](docs/screenshots/emberkai-light.png)](docs/screenshots/emberkai-light.png) |

Accents change the selected tabs, controls, and links:

| Teal | Rose | Ember |
| --- | --- | --- |
| [![Emberkai Islands Teal](docs/screenshots/emberkai-teal.png)](docs/screenshots/emberkai-teal.png) | [![Emberkai Islands Rose](docs/screenshots/emberkai-rose.png)](docs/screenshots/emberkai-rose.png) | [![Emberkai Islands Ember](docs/screenshots/emberkai-ember.png)](docs/screenshots/emberkai-ember.png) |

### Features

Emberkai Islands Contrast, compact mode, with the matching No Italics scheme:

![Emberkai Islands Contrast editor preview](docs/screenshots/emberkai-contrast-compact.png)

Emberkai Islands Teal in the diff viewer:

![Emberkai Islands Teal diff preview](docs/screenshots/emberkai-teal-diff.png)

| ANSI console colors | Optional semantic highlighting |
| --- | --- |
| [![Emberkai Teal normal and bright ANSI console colors](docs/screenshots/emberkai-teal-console.png)](docs/screenshots/emberkai-teal-console.png) | [![Emberkai Contrast semantic highlighting for parameters and local variables](docs/screenshots/emberkai-semantic-highlighting.png)](docs/screenshots/emberkai-semantic-highlighting.png) |

## Build and install

```sh
./gradlew buildPlugin
```

1. Open **Settings → Plugins → gear menu → Install Plugin from Disk…** and
   select the ZIP from `build/distributions/`.
2. Choose an Emberkai theme under **Settings → Appearance & Behavior → Appearance**.
3. For no italics, choose the matching scheme under **Settings → Editor → Color Scheme**.

Optional [semantic highlighting](docs/semantic-highlighting.md) gives individual
parameters and local variables colors from a range matched to your palette.

With red-green color vision deficiency, turn on **Settings → Appearance &
Behavior → Appearance → Accessibility → Adjust colors for red-green vision
deficiency**. Added lines and files then turn cyan and modified ones violet,
while deleted stays rose, in the gutter, diff viewer, file colors, and coverage.

## Optional file icons

Install [Symbols Icons](https://github.com/joansgarcia/jetbrains-symbols) separately
to use its file and folder icons with Emberkai. The common Symbols colors follow
the selected Emberkai palette automatically. Contrast variants brighten neutral
icons; Teal, Rose, and Ember keep their palette's icon colors. Icons keep their colors
when selected in the Project panel.

Emberkai uses JetBrains' global SVG color replacements. Other icons using the
same source colors can also change. The replacements are active whenever an
Emberkai theme is selected, even without Symbols installed. See
[icon color support](docs/icon-colors.md) for the mappings and limitations.

## Other plugins

Rainbow Brackets follows the palette at every level. For plugins that keep
their colors in their own settings, such as IdeaVim, see
[third-party plugins](docs/third-party-plugins.md).

## Development

To preview in a development IDE, run `./gradlew runIde`. To regenerate the
editor screenshots, run `./gradlew screenshots`; see
[taking new screenshots](docs/screenshots/README.md#taking-new-screenshots).
Checks: `./gradlew check verifyPluginStructure verifyPlugin`. See [validation](docs/validation.md)
for the visual smoke test.

[Release instructions](docs/releasing.md) · [Changelog](CHANGELOG.md) ·
[Report an issue](https://github.com/khopland/emberkai-intellij/issues)

## Credits

[Neokai by tautastic](https://github.com/tautastic/neokai),
[Monokai Pro Theme by Subtheme](https://github.com/espositocode/monokai-pro),
and the original [Monokai color design](https://monokai.pro).

Licensed under [Apache 2.0](LICENSE), with inherited [MIT notices](NOTICE).
