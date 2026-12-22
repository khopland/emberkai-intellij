import com.intellij.ide.ui.UITheme;
import com.intellij.ide.ui.UIThemeBean;
import com.intellij.ide.ui.UIThemeBeanKt;
import com.intellij.ide.ui.ColorMapKt;
import com.intellij.codeHighlighting.RainbowHighlighter;
import com.intellij.lang.Language;
import com.intellij.openapi.editor.colors.TextAttributesKey;
import com.intellij.openapi.editor.colors.TextAttributesScheme;
import com.intellij.openapi.editor.markup.TextAttributes;
import com.intellij.openapi.options.SchemeMetaInfo;
import com.intellij.openapi.util.IconLoader;
import com.intellij.ui.ExperimentalUI;
import com.intellij.ui.svg.SvgKt;
import com.intellij.util.SVGLoader;
import kotlin.Unit;
import kotlin.jvm.functions.Function2;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.file.*;
import java.util.*;
import javax.swing.UIDefaults;

class ThemeCheck {
  static final ClassLoader LOADER = UITheme.class.getClassLoader();
  static final Map<UITheme, UIThemeBean> BEANS = new IdentityHashMap<>();
  static final Function2<String, Throwable, Unit> WARN = (message, error) -> { throw new AssertionError(message, error); };
  static UIThemeBean read(byte[] data) throws Exception {
    Object parser;
    try {
      Class<?> factoryType = Class.forName("tools.jackson.core.json.JsonFactory");
      Class<?> contextType = Class.forName("tools.jackson.core.ObjectReadContext");
      Object factory = factoryType.getConstructor().newInstance();
      Object context = contextType.getMethod("empty").invoke(null);
      parser = factoryType.getMethod("createParser", contextType, byte[].class).invoke(factory, context, data);
    } catch (ClassNotFoundException oldJackson) {
      Class<?> factoryType = Class.forName("com.fasterxml.jackson.core.JsonFactory");
      Object factory = factoryType.getConstructor().newInstance();
      parser = factoryType.getMethod("createParser", byte[].class).invoke(factory, (Object)data);
    }
    var readTheme = Arrays.stream(UIThemeBeanKt.class.getMethods()).filter(method -> method.getName().equals("readTheme")).findFirst().orElseThrow();
    UIThemeBean bean = (UIThemeBean)readTheme.invoke(null, parser, WARN);
    ((AutoCloseable)parser).close();
    return bean;
  }
  static UITheme load(UITheme parent, byte[] data, String id) throws Exception {
    UIThemeBean bean = read(data);
    if (parent != null) UIThemeBeanKt.importFromParentTheme(bean, BEANS.get(parent));
    ColorMapKt.initializeNamedColors(bean, WARN);
    UITheme theme = new UITheme(id, bean, null, null, null, LOADER);
    BEANS.put(theme, bean);
    return theme;
  }
  static UITheme builtin(UITheme parent, String resource, String id) throws Exception {
    try (InputStream stream = LOADER.getResourceAsStream(resource)) {
      if (stream == null) throw new AssertionError(resource);
      return load(parent, stream.readAllBytes(), id);
    }
  }
  static void check(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
  }
  static double luminance(Color color) {
    double[] weights = {0.2126, 0.7152, 0.0722};
    int[] channels = {color.getRed(), color.getGreen(), color.getBlue()};
    double result = 0;
    for (int i = 0; i < 3; i++) {
      double value = channels[i] / 255.0;
      result += weights[i] * (value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4));
    }
    return result;
  }
  static double contrast(Color a, Color b) {
    double first = luminance(a), second = luminance(b);
    return (Math.max(first, second) + 0.05) / (Math.min(first, second) + 0.05);
  }
  static double distance(Color a, Color b) {
    return Math.hypot(Math.hypot(a.getRed() - b.getRed(), a.getGreen() - b.getGreen()), a.getBlue() - b.getBlue());
  }
  static Color color(UIDefaults defaults, String key) {
    Color result = defaults.getColor(key);
    check(result != null, "Missing color: " + key + " = " + defaults.get(key));
    return result;
  }
  static final Map<String,UITheme> THEMES = new HashMap<>();
  static final Map<String,String[]> PROVIDERS = new LinkedHashMap<>();
  static final Set<String> LOADING = new HashSet<>();
  static Path RESOURCES;
  static UITheme provider(String id) throws Exception {
    if (THEMES.containsKey(id)) return THEMES.get(id);
    check(LOADING.add(id), "Cyclic theme inheritance: " + id);
    String[] data = PROVIDERS.get(id);
    check(data != null, "Missing theme parent: " + id);
    String parent = data[2].isEmpty() ? (String)com.intellij.ide.ui.laf.UiThemeProviderListManager.class.getField("DEFAULT_DARK_PARENT_THEME").get(null) : data[2];
    UITheme result = load(provider(parent), Files.readAllBytes(RESOURCES.resolve(data[1])), id);
    LOADING.remove(id);
    THEMES.put(id,result);
    return result;
  }
  static org.jdom.Element xml(Path path) throws Exception {
    return com.intellij.openapi.util.JDOMUtil.load(Files.readAllBytes(path));
  }
  static Map<String,com.intellij.openapi.editor.markup.TextAttributes> attributes(org.jdom.Element root) {
    return attributes(root, null);
  }
  static Map<String,Color> colors(org.jdom.Element root) {
    return colors(root, null);
  }
  // A color blindness setting, such as "deuteranopia", reads that attribute instead of "value"
  // where an option has one, as IntelliJ does when its vision deficiency option is on.
  static com.intellij.openapi.editor.colors.impl.TextAttributesReader reader(String deficiency) {
    var reader = new com.intellij.openapi.editor.colors.impl.TextAttributesReader();
    if (deficiency != null) reader.setAttribute(deficiency);
    return reader;
  }
  static Map<String,com.intellij.openapi.editor.markup.TextAttributes> attributes(org.jdom.Element root, String deficiency) {
    var result = new HashMap<String,com.intellij.openapi.editor.markup.TextAttributes>();
    for (org.jdom.Element option : root.getChild("attributes").getChildren("option")) {
      result.put(option.getAttributeValue("name"),reader(deficiency).readAttributes(option.getChild("value"), null));
    }
    return result;
  }
  static Map<String,Color> colors(org.jdom.Element root, String deficiency) {
    var result = new HashMap<String,Color>();
    for (org.jdom.Element option : root.getChild("colors").getChildren("option")) {
      result.put(option.getAttributeValue("name"),reader(deficiency).read(Color.class, option));
    }
    return result;
  }

  // Red-green vision deficiency simulation (Machado, Oliveira, and Fernandes 2009, severity 1)
  // in linear RGB, compared as OKLab distance x 100.
  static final Map<String,double[][]> DEFICIENCIES = Map.of(
    "deuteranopia", new double[][]{{0.367322, 0.860646, -0.227968}, {0.280085, 0.672501, 0.047413}, {-0.011820, 0.042940, 0.968881}},
    "protanopia", new double[][]{{0.152286, 1.052583, -0.204868}, {0.114503, 0.786281, 0.099216}, {-0.003882, -0.048116, 1.051998}});
  static double[] oklab(Color color, double[][] matrix) {
    double[] linear = new double[3];
    int[] channels = {color.getRed(), color.getGreen(), color.getBlue()};
    for (int i = 0; i < 3; i++) {
      double value = channels[i] / 255.0;
      linear[i] = value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
    }
    double[] seen = new double[3];
    for (int i = 0; i < 3; i++)
      seen[i] = Math.max(0, Math.min(1, matrix[i][0] * linear[0] + matrix[i][1] * linear[1] + matrix[i][2] * linear[2]));
    double l = Math.cbrt(0.4122214708 * seen[0] + 0.5363325363 * seen[1] + 0.0514459929 * seen[2]);
    double m = Math.cbrt(0.2119034982 * seen[0] + 0.6806995451 * seen[1] + 0.1073969566 * seen[2]);
    double s = Math.cbrt(0.0883024619 * seen[0] + 0.2817188376 * seen[1] + 0.6299787005 * seen[2]);
    return new double[]{0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
                        1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
                        0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s};
  }
  static double seenDistance(Color a, Color b, double[][] matrix) {
    double[] first = oklab(a, matrix), second = oklab(b, matrix);
    return 100 * Math.sqrt(Math.pow(first[0] - second[0], 2) + Math.pow(first[1] - second[1], 2) + Math.pow(first[2] - second[2], 2));
  }

  static final Set<String> JETBRAINS_COLORS = Set.of(
    "3574f0", "3573f0", "3871e1", "2f5eb9", "548af7", "3671e5", "366acf", "35538f", "375fad", "1d2336");
  static final Set<String> DARCULA_UI_COLORS = Set.of(
    "313b45", "343638", "3c3f41", "2f475e", "bbbbbb", "7a7a7a", "9a9da1", "585858",
    "589df6", "4f73a8", "499c54", "c31e8c", "0055ff", "00f3f3");
  // IntelliJ Light's cool grays and blues, which stock Islands Light still uses as literals.
  static final Set<String> LIGHT_UI_COLORS = Set.of(
    "ebecf0", "dfe1e5", "e9eaec", "c9ccd6", "a8adbd", "383a42", "27282e", "a0bdf8", "2e55a3", "3875d6", "3d7dcc", "db3b4b");
  // Licensing, profiler, and retired plugin UI that Emberkai leaves to the IDE.
  static final String VENDOR_KEYS =
    "(Profiler|LineProfiler|CompilationCharts|CodeWithMe|Recap|TrialWidget|PackageSearch|FlameGraph|"
    + "Managed|ManagedIde\\w*|UnattendedHostStatus|LicenseDialog|NuGet)\\b.*";
  static final Set<String> FOREIGN_COLORS = Set.of(
    "f59762", "f78c6c", "f65f87", "87cefa", "ffd700", "da70d6", "e91e63", "c1c0c0", "939393",
    "b7b6b6", "848383", "59575a", "4b1515", "264b33", "12404b", "3b514d", "4d6168", "9373a5",
    "c7c8f5", "219598", "39adb5", "c4b3a3", "536c46", "fcfafa", "646877", "a2a2a2", "727272",
    "808080", "dbdbdb", "404040", "fffbf7", "19181a", "7867e7", "5789dd");

  // Language keys that share a role with Java or Language Defaults, so that classes, type
  // parameters, decorators, and constants look alike in every language. Python and Go are not
  // bundled, so the base scheme check cannot see their keys.
  static final Map<String,String> LANGUAGE_ROLES = new LinkedHashMap<>() {{
    put("KOTLIN_CLASS", "CLASS_NAME_ATTRIBUTES");
    put("KOTLIN_ABSTRACT_CLASS", "CLASS_NAME_ATTRIBUTES");
    put("JS.CLASS", "CLASS_NAME_ATTRIBUTES");
    put("TS.PRIMITIVE.TYPES", "CLASS_NAME_ATTRIBUTES");
    put("TS.TYPE_PARAMETER", "TYPE_PARAMETER_NAME_ATTRIBUTES");
    put("PY.TYPE_PARAMETER", "TYPE_PARAMETER_NAME_ATTRIBUTES");
    put("KOTLIN_ENUM_ENTRY", "DEFAULT_CONSTANT");
    put("TS.ENUM_MEMBER", "DEFAULT_CONSTANT");
    put("KOTLIN_WRAPPED_INTO_REF", "DEFAULT_LOCAL_VARIABLE");
    put("JS.GLOBAL_FUNCTION", "DEFAULT_FUNCTION_DECLARATION");
    put("JS.PARAMETER", "DEFAULT_PARAMETER");
    put("PY.DECORATOR", "DEFAULT_METADATA");
    put("PY.ANNOTATION", "DEFAULT_CLASS_REFERENCE");
    put("YAML_SCALAR_LIST", "DEFAULT_STRING");
    put("YAML_TEXT", "DEFAULT_STRING");
    put("org.toml.BOOLEAN", "JSON.KEYWORD");
    put("CUSTOM_NUMBER_ATTRIBUTES", "DEFAULT_NUMBER");
  }};
  static final Set<String> PUNCTUATION = Set.of("DEFAULT_BRACES", "DEFAULT_BRACKETS", "DEFAULT_COMMA", "DEFAULT_DOC_MARKUP",
    "DEFAULT_DOT", "DEFAULT_HIGHLIGHTED_REFERENCE", "DEFAULT_PARENTHS", "DEFAULT_SEMICOLON");
  // One key per palette role. Light must give every key with a role's dark color that role's light color.
  static final List<String> SYNTAX_ROLES = List.of("DEFAULT_KEYWORD", "DEFAULT_CONSTANT", "DEFAULT_STRING",
    "DEFAULT_FUNCTION_DECLARATION", "DEFAULT_METADATA", "DEFAULT_NUMBER", "NOT_USED_ELEMENT_ATTRIBUTES", "DEFAULT_LINE_COMMENT");

  static final java.util.regex.Pattern HEX_COLOR = java.util.regex.Pattern.compile("#?[0-9a-fA-F]{6}([0-9a-fA-F]{2})?");
  static final java.util.regex.Pattern DARCULA_ADDITION = java.util.regex.Pattern.compile("<additionalTextAttributes\\b[^>]*>");
  static final java.util.regex.Pattern ADDITION_FILE = java.util.regex.Pattern.compile("\\bfile=\"/?([^\"]+)\"");

  static void collectColored(org.jdom.Element root, String origin, Map<String,String> result) {
    var options = new ArrayList<org.jdom.Element>(root.getChildren("option"));
    for (var section : List.of("colors", "attributes"))
      if (root.getChild(section) != null) options.addAll(root.getChild(section).getChildren("option"));
    for (var option : options) {
      if (option.getAttributeValue("baseAttributes") != null) continue;
      var values = option.getChild("value") == null ? List.of(option) : option.getChild("value").getChildren("option");
      for (var value : values) {
        String field = value == option ? "value" : value.getAttributeValue("name");
        String color = value.getAttributeValue("value");
        if (color != null && HEX_COLOR.matcher(color).matches()
            && (value == option || field.endsWith("COLOR") || field.equals("FOREGROUND") || field.equals("BACKGROUND")))
          result.putIfAbsent(option.getAttributeValue("name"), origin);
      }
    }
  }

  // Keys a base scheme (Darcula, or Default for light schemes) and bundled plugins' additions to
  // it color explicitly. Emberkai extends these schemes, so any key it does not redefine shows
  // the base scheme's colors.
  static Map<String,String> parentColoredKeys(Path ide, String parent) throws Exception {
    var result = new TreeMap<String,String>();
    try (InputStream stream = LOADER.getResourceAsStream("DefaultColorSchemesManager.xml")) {
      check(stream != null, "Missing DefaultColorSchemesManager.xml");
      for (var scheme : com.intellij.openapi.util.JDOMUtil.load(stream.readAllBytes()).getChildren("scheme"))
        if (parent.equals(scheme.getAttributeValue("name"))) collectColored(scheme, parent, result);
    }
    // Plugins may register an addition in one jar and ship the file in another jar of the same plugin.
    var groups = new TreeMap<Path,List<java.util.zip.ZipFile>>();
    try (var files = Files.walk(ide)) {
      for (Path jar : files.filter(p -> p.toString().endsWith(".jar")).sorted().toList()) {
        Path relative = ide.relativize(jar);
        if (!relative.startsWith("lib") && !relative.startsWith("plugins")) continue;
        Path group = relative.startsWith("plugins") ? relative.subpath(0, 2) : relative.subpath(0, 1);
        try { groups.computeIfAbsent(group, g -> new ArrayList<>()).add(new java.util.zip.ZipFile(jar.toFile())); }
        catch (java.io.IOException notAnArchive) { }
      }
    }
    try {
      for (var jars : groups.values()) {
        for (var jar : jars) {
          for (var entry : Collections.list(jar.entries())) {
            String name = entry.getName();
            if (!name.endsWith(".xml") || (name.contains("/") && !name.startsWith("META-INF/"))) continue;
            String descriptor = new String(jar.getInputStream(entry).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            if (!descriptor.contains("additionalTextAttributes")) continue;
            var tags = DARCULA_ADDITION.matcher(descriptor);
            while (tags.find()) {
              if (!tags.group().contains("scheme=\"" + parent + "\"")) continue;
              var fileMatch = ADDITION_FILE.matcher(tags.group());
              check(fileMatch.find(), parent + " addition without file: " + tags.group());
              String file = fileMatch.group(1).endsWith(".xml") ? fileMatch.group(1) : fileMatch.group(1) + ".xml";
              // Prefer the registering jar, then its plugin; split frontend modules use platform files.
              var owner = java.util.stream.Stream.of(java.util.stream.Stream.of(jar), jars.stream(),
                  groups.values().stream().flatMap(List::stream)).flatMap(s -> s)
                .filter(candidate -> candidate.getEntry(file) != null).findFirst();
              check(owner.isPresent(), "Missing " + parent + " addition: " + jar.getName() + " / " + file);
              collectColored(com.intellij.openapi.util.JDOMUtil.load(owner.get().getInputStream(owner.get().getEntry(file)).readAllBytes()), file, result);
            }
          }
        }
      }
    } finally {
      for (var jars : groups.values()) for (var jar : jars) jar.close();
    }
    check(result.size() > 300, parent + " scheme keys not found: " + result.size());
    return result;
  }

  static Map<String,Color> schemeColors(org.jdom.Element root) {
    var result = new HashMap<String,Color>();
    colors(root).forEach((key, value) -> { if (value != null) result.put(key, value); });
    attributes(root).forEach((key, value) -> {
      if (value == null) return;
      if (value.getForegroundColor() != null) result.put(key + ".foreground", value.getForegroundColor());
      if (value.getBackgroundColor() != null) result.put(key + ".background", value.getBackgroundColor());
      if (value.getEffectColor() != null) result.put(key + ".effect", value.getEffectColor());
      if (value.getErrorStripeColor() != null) result.put(key + ".stripe", value.getErrorStripeColor());
    });
    return result;
  }

  // Use the real semantic keys and gradient generator without starting an IDE.
  // A lightweight scheme avoids application services used to adjust colors
  // around language-specific diagnostics in a running editor.
  record SemanticScheme(Map<String,TextAttributes> attributes, Properties getMetaProperties)
      implements TextAttributesScheme, SchemeMetaInfo {
    public TextAttributes getAttributes(TextAttributesKey key) {
      return attributes.get(key.getExternalName());
    }
  }

  static void checkSemanticRange(Path path) throws Exception {
    var root = xml(path);
    var attrs = attributes(root);
    var properties = new Properties();
    if (root.getChild("metaInfo") != null) {
      for (var entry : root.getChild("metaInfo").getChildren("property"))
        properties.setProperty(entry.getAttributeValue("name"), entry.getText());
    }
    var scheme = new SemanticScheme(attrs, properties);
    check(!RainbowHighlighter.isRainbowEnabledWithInheritance(scheme, Language.ANY),
          "Semantic highlighting must remain opt-in: " + path);
    check(properties.stringPropertyNames().stream().noneMatch(RainbowHighlighter::isRainbowKey),
          "Do not override language-specific semantic preferences: " + path);
    check(attrs.keySet().stream().noneMatch(k -> k.startsWith("RAINBOW_TEMP_")),
          "Do not persist IDE-generated semantic colors: " + path);
    for (var key : RainbowHighlighter.RAINBOW_COLOR_KEYS) {
      var value = attrs.get(key.getExternalName());
      check(value != null && value.getForegroundColor() != null && value.getFontType() == 0,
            "Plain semantic color stop: " + path + " / " + key);
    }
    Color[] generated = RainbowHighlighter.testRainbowGenerateColors(scheme);
    check(generated.length == 21 && new HashSet<>(List.of(generated)).size() == 21,
          "Distinct interpolated semantic colors: " + path);
    Color background = attrs.get("TEXT").getBackgroundColor();
    Color caretRow = colors(root).get("CARET_ROW_COLOR");
    double threshold = path.getFileName().toString().contains("-contrast") ? 5.5 : 4.5;
    for (Color value : generated)
      check(contrast(value, background) >= threshold && contrast(value, caretRow) >= threshold,
            "Semantic range readability: " + path);
    // Check the native on/off toggle against a copy of this scheme's metadata.
    RainbowHighlighter.setRainbowEnabled(scheme, null, true);
    check(RainbowHighlighter.isRainbowEnabledWithInheritance(scheme, Language.ANY), "Enable semantics");
    RainbowHighlighter.setRainbowEnabled(scheme, null, false);
    check(!RainbowHighlighter.isRainbowEnabledWithInheritance(scheme, Language.ANY), "Disable semantics");
  }

  static void checkIconPalette(UITheme theme, Map<String,TextAttributes> attrs, String family) throws Exception {
    UIThemeBean bean = BEANS.get(theme);
    var colors = bean.colorMap.map;
    for (var entry : Map.of("icon-yellow", "DEFAULT_STRING", "icon-blue", "CONSOLE_BLUE_OUTPUT",
                            "icon-cyan", "DEFAULT_METADATA", "icon-purple", "DEFAULT_NUMBER").entrySet()) {
      check(attrs.get(entry.getValue()).getForegroundColor().equals(colors.get(entry.getKey())),
            "Icon color follows palette: " + theme.getName() + " / " + entry.getKey());
    }

    // Inheritance is already resolved above. Select the New UI scope without
    // starting application services to look up the parent theme again.
    UIThemeBean iconTheme = new UIThemeBean();
    iconTheme.name = "Dark";
    iconTheme.dark = bean.dark;
    iconTheme.colorMap = bean.colorMap;
    iconTheme.icons = bean.icons;
    iconTheme.iconColorOnSelectionMap = bean.iconColorOnSelectionMap;
    var factory = Arrays.stream(Class.forName("com.intellij.ide.ui.UIThemeKt").getDeclaredMethods())
      .filter(method -> method.getName().equals("createTheme")).findFirst().orElseThrow();
    factory.setAccessible(true);
    var nativeTheme = (UITheme)factory.invoke(null, iconTheme, null, LOADER, null, theme.getId(), WARN);
    var provider = nativeTheme.getColorPatcher();
    check(provider != null, "Missing icon color patcher: " + theme.getName());
    var selectedProvider = nativeTheme.selectionColorPatcher;
    check(selectedProvider != null, "Missing selected icon color patcher: " + theme.getName());
    checkIconColor(selectedProvider, "/symbols/icons/files/xml.svg", "#EA580C", colors.get("text-warning"));
    var mappings = (Map<?,?>)bean.icons.get("ColorPalette");
    // Checked checkboxes and radio buttons otherwise keep JetBrains' brand blue.
    for (String key : List.of("Checkbox.Background.Selected", "Checkbox.Border.Selected", "Checkbox.Focus.Wide"))
      check("accent".equals(mappings.get(key)), "Checkbox follows the accent: " + theme.getName() + " / " + key);
    check("text-over-accent".equals(mappings.get("Checkbox.Foreground.Selected")), "Checkbox mark contrasts with the accent: " + theme.getName());
    // New UI themes take the unsuffixed names; the IDE logs a warning for each .Dark key.
    check(mappings.keySet().stream().noneMatch(key -> key.toString().startsWith("Checkbox.") && key.toString().endsWith(".Dark")),
          "Checkbox palette keys without the deprecated .Dark suffix: " + theme.getName());
    for (var entry : mappings.entrySet()) {
      // Parent themes also contribute palette entries for built-in controls.
      if (!entry.getKey().toString().startsWith("#")) continue;
      Color expected = colors.get(entry.getValue());
      check(expected != null, "Unknown named icon color: " + entry);
      checkIconColor(provider, "/symbols/icons/files/java.svg", entry.getKey().toString(), expected);
      checkIconColor(provider, "/symbols/icons/folders/folder.svg", entry.getKey().toString(), expected);
    }
    var base = read(Files.readAllBytes(RESOURCES.resolve("islands/" + family + ".theme.json")));
    var symbolsMappings = (Map<?,?>)base.icons.get("ColorPalette");
    for (var entry : symbolsMappings.entrySet()) {
      // Named keys such as Checkbox.Background.Selected patch SVG elements by ID.
      if (!entry.getKey().toString().startsWith("#")) continue;
      Color expected = colors.get(entry.getValue());
      checkIconColor(selectedProvider, "/symbols/icons/files/java.svg", entry.getKey().toString(), expected);
      checkIconColor(selectedProvider, "/symbols/icons/folders/folder.svg", entry.getKey().toString(), expected);
    }
    // Built-in selected icons must keep their inherited selection colors too.
    for (var entry : bean.iconColorOnSelectionMap.map.entrySet())
      checkIconColor(selectedProvider, "/actions/test.svg", entry.getKey(), entry.getValue());
    checkIconColor(provider, "/symbols/icons/files/java.svg", "#F87171", attrs.get("DEFAULT_KEYWORD").getForegroundColor());
    checkIconColor(provider, "/symbols/icons/files/js.svg", "#F59E0B", attrs.get("DEFAULT_STRING").getForegroundColor());
    checkIconColor(provider, "/symbols/icons/files/code-blue.svg", "#2563EB", attrs.get("CONSOLE_BLUE_OUTPUT").getForegroundColor());
    checkIconColor(provider, "/symbols/icons/files/code-green.svg", "#16A34A", attrs.get("DEFAULT_FUNCTION_DECLARATION").getForegroundColor());
    checkIconColor(provider, "/symbols/icons/folders/folder.svg", "#64748B", colors.get("icon-default-stroke"));
    checkIconColor(provider, "/symbols/icons/files/claude.svg", "#D97656", Color.decode("#D97656"));
    checkIconColor(selectedProvider, "/symbols/icons/files/claude.svg", "#D97656", Color.decode("#D97656"));
    checkIconColor(provider, "/other-plugin/icon.svg", "#F87171", attrs.get("DEFAULT_KEYWORD").getForegroundColor());
    checkIconSelectionPainting(nativeTheme, colors.get("text-warning"));
  }

  static void checkIconSelectionPainting(UITheme theme, Color expected) throws Exception {
    Path fixture = Files.createTempFile("emberkai-selected-icon-", ".svg");
    var previousProvider = SVGLoader.getColorPatcherProvider();
    try {
      Files.writeString(fixture, """
        <svg xmlns="http://www.w3.org/2000/svg" width="16" height="16">
          <rect x="2" y="2" width="12" height="12" fill="#EA580C"/>
        </svg>
        """);
      IconLoader.activate();
      SVGLoader.setColorPatcherProvider(theme.getColorPatcher());
      var icon = IconLoader.findIcon(fixture.toUri().toURL(), true);
      check(icon != null, "Load selection fixture");
      // The selected renderer calls colorPatchedIcon, replacing the normal
      // patcher. Paint the cached icon before, during, and after selection.
      for (var state : List.of(icon, SvgKt.colorPatchedIcon(icon, theme.selectionColorPatcher), icon)) {
        var image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
          state.paintIcon(null, graphics, 0, 0);
        } finally {
          graphics.dispose();
        }
        check(image.getRGB(8, 8) == expected.getRGB(), "Preserve rendered icon color on selection: " + theme.getId());
      }
    } finally {
      SVGLoader.setColorPatcherProvider(previousProvider);
      Files.deleteIfExists(fixture);
    }
  }

  static void checkIconColor(SVGLoader.SvgElementColorPatcherProvider provider, String path, String source, Color expected) {
    var attributes = new HashMap<String,String>();
    attributes.put("fill", source);
    attributes.put("stroke", source);
    attributes.put("stroke-width", "2");
    var patcher = provider.attributeForPath(path);
    check(patcher != null, "Missing SVG patcher: " + path);
    patcher.patchColors(attributes);
    check(expected.equals(Color.decode(attributes.get("fill"))) && expected.equals(Color.decode(attributes.get("stroke"))),
          "SVG fill/stroke mapping: " + path + " / " + source + " -> " + attributes);
    check("2".equals(attributes.get("stroke-width")), "Preserve SVG geometry: " + path);
  }

  public static void main(String[] args) throws Exception {
    check(ExperimentalUI.isNewUI(), "Validate the same New UI defaults used by the IDE");
    RESOURCES = Path.of(args[0]);
    UITheme darcula = builtin(null,"themes/darcula.theme.json","Darcula");
    UITheme dark = builtin(darcula,"themes/expUI/expUI_dark.theme.json","ExperimentalDark");
    UITheme islands = builtin(dark,"themes/islands/ManyIslandsDark.theme.json","Islands Dark");
    THEMES.put("Darcula",darcula); THEMES.put("ExperimentalDark",dark); THEMES.put("Islands Dark",islands);
    UITheme intellij = builtin(null,"themes/intellijlaf.theme.json","IntelliJ");
    UITheme light = builtin(intellij,"themes/expUI/expUI_light.theme.json","ExperimentalLight");
    UITheme lightHeader = builtin(light,"themes/expUI/expUI_light_with_light_header.theme.json","ExperimentalLightWithLightHeader");
    UITheme islandsLight = builtin(lightHeader,"themes/islands/ManyIslandsLight.theme.json","Islands Light");
    THEMES.put("IntelliJ",intellij); THEMES.put("ExperimentalLight",light);
    THEMES.put("ExperimentalLightWithLightHeader",lightHeader); THEMES.put("Islands Light",islandsLight);
    var descriptor = xml(RESOURCES.resolve("META-INF/plugin.xml"));
    Set<String> paths = new HashSet<>(), names = new HashSet<>();
    for (var entry : descriptor.getChild("extensions").getChildren("themeProvider")) {
      String id = entry.getAttributeValue("id");
      String path = entry.getAttributeValue("path").substring(1);
      check(paths.add(path), "Duplicate theme path: " + path);
      UIThemeBean bean = read(Files.readAllBytes(RESOURCES.resolve(path)));
      check(names.add(bean.name), "Duplicate theme name: " + bean.name);
      check(bean.dark != path.contains("-light"), "Dark themes, except Light: " + path);
      check(PROVIDERS.put(id, new String[]{id, path, bean.parentTheme == null ? "" : bean.parentTheme}) == null, "Duplicate provider id: " + id);
    }
    Set<String> expectedPaths = new HashSet<>();
    for (String variant : List.of("", "-contrast", "-teal", "-rose", "-ember", "-light", "-light-contrast"))
      expectedPaths.add("islands/emberkai" + variant + ".theme.json");
    check(paths.equals(expectedPaths), "Complete Islands preset matrix");
    try (var files = Files.walk(RESOURCES)) {
      Set<String> actual = new HashSet<>(files.filter(p -> p.toString().endsWith(".theme.json")).map(p -> RESOURCES.relativize(p).toString().replace('\\', '/')).toList());
      check(actual.equals(paths), "Unregistered or missing theme resources");
    }
    Map<String,String> bundledSchemes = new HashMap<>();
    Set<String> schemeNames = new HashSet<>();
    for (var entry : descriptor.getChild("extensions").getChildren("bundledColorScheme")) {
      String path = entry.getAttributeValue("path") + ".xml";
      String name = entry.getAttributeValue("id");
      var scheme = xml(RESOURCES.resolve(path));
      check(name != null && name.equals(scheme.getAttributeValue("name")), "Scheme registration name: " + path);
      check(bundledSchemes.put(path, name) == null, "Duplicate scheme path: " + path);
      check(schemeNames.add(name), "Duplicate scheme name: " + name);
    }
    int contrastThemes=0, accentThemes=0, islandThemes=0, lightThemes=0;
    String[] ansi={"BLACK","RED","GREEN","YELLOW","BLUE","MAGENTA","CYAN","GRAY","DARKGRAY","RED_BRIGHT","GREEN_BRIGHT","YELLOW_BRIGHT","BLUE_BRIGHT","MAGENTA_BRIGHT","CYAN_BRIGHT","WHITE"};
    for(String id:PROVIDERS.keySet()) {
      UITheme theme=provider(id);
      String file=Path.of(PROVIDERS.get(id)[1]).getFileName().toString();
      boolean isLight=file.contains("-light");
      // Light has its own palette and syntax colors; the other presets share the base family's.
      String family=file.replace(".theme.json","").split("-")[0]+(isLight?"-light":"");
      boolean isContrast=file.contains("-contrast");
      boolean isAccent=file.contains("-teal")||file.contains("-rose")||file.contains("-ember");
      UIDefaults defaults=new UIDefaults(); theme.applyTheme(defaults);
      String schemePath = theme.getEditorSchemeId().substring(1);
      var scheme=xml(RESOURCES.resolve(schemePath));
      // Project/plugin reloads must be able to load the scheme independently of
      // theme discovery, which replaces the theme's XML path with its scheme name.
      check(scheme.getAttributeValue("name").equals(bundledSchemes.get(schemePath)),
            "Theme scheme must be explicitly bundled for reloads: " + theme.getName() + " / " + schemePath);
      var attrs=attributes(scheme); var colors=colors(scheme);
      checkIconPalette(theme, attrs, family);
      var original=attributes(xml(RESOURCES.resolve("schemes/"+family+".xml")));
      Color background=attrs.get("TEXT").getBackgroundColor();
      for (String key : List.of("STATIC_METHOD_ATTRIBUTES", "STATIC_METHOD_IMPORTED_ATTRIBUTES"))
        check(attrs.get("DEFAULT_STATIC_METHOD").equals(attrs.get(key)), "Java static methods follow palette/font style: " + key);
      check(background.equals(original.get("TEXT").getBackgroundColor()),"Preserved background: "+theme.getName());
      // Light Contrast darkens the Light palette instead of keeping it: every syntax color keeps its
      // style and maps to one darker color, so roles that shared a color still do.
      var darkened = new HashMap<Color,Color>();
      for (String key : original.keySet()) {
        if (!key.startsWith("DEFAULT_") || key.contains("COMMENT")) continue;
        var before = original.get(key);
        var after = attrs.get(key);
        if (!(isLight && isContrast)) {
          // Contrast also brightens punctuation, so it is not dimmer than comments.
          check((isContrast && PUNCTUATION.contains(key)) || before.equals(after), "Preserved syntax: " + theme.getName() + " / " + key);
          continue;
        }
        check(after != null && before.getFontType() == after.getFontType() && before.getEffectType() == after.getEffectType()
              && Objects.equals(before.getBackgroundColor(), after.getBackgroundColor()), "Light Contrast keeps syntax styles: " + key);
        if (before.getForegroundColor() == null) continue;
        var previous = darkened.putIfAbsent(before.getForegroundColor(), after.getForegroundColor());
        check((previous == null || previous.equals(after.getForegroundColor()))
              && luminance(after.getForegroundColor()) <= luminance(before.getForegroundColor()),
              "Light Contrast darkens each syntax color consistently: " + key);
      }
      {
        for(String key:List.of("DIFF_INSERTED","DIFF_DELETED","DIFF_MODIFIED","DIFF_CONFLICT")) {
          var value=attrs.get(key);
          check(value.getBackgroundColor()!=null&&value.getForegroundColor()!=null&&value.getErrorStripeColor()!=null,"Diff fields: "+key);
          check(contrast(value.getBackgroundColor(),attrs.get("TEXT").getForegroundColor())>=4.5,"Diff readability");
        }
        Set<Integer> consoleColors=new HashSet<>();
        for(String color:ansi) consoleColors.add(attrs.get("CONSOLE_"+color+"_OUTPUT").getForegroundColor().getRGB());
        check(consoleColors.size()==16,"Distinct ANSI colors: "+theme.getName());
        check(!attrs.containsKey("CONSOLE_OUTPUT"), "Console must inherit the editor background");
        Color blue = attrs.get("CONSOLE_BLUE_OUTPUT").getForegroundColor();
        check(blue.getBlue() > blue.getRed() && blue.getBlue() > blue.getGreen(), "ANSI blue hue");
        check(colors.get("MODIFIED_LINES_COLOR").equals(attrs.get("DIFF_MODIFIED").getErrorStripeColor()), "Matching diff/gutter color");
      }
      if(defaults.getInt("Islands")==1) {
        var palette=BEANS.get(theme).colorMap.map;
        check(color(defaults,"ToolWindow.Button.selectedBackground").equals(palette.get("accent")),"Selected tool window uses preset accent: "+theme.getName());
        // Light fills its bright accent with dark text; the dark themes use the surface color.
        check(color(defaults,"ToolWindow.Button.selectedForeground").equals(palette.get(isLight ? "text-over-accent" : "surface")),"Selected tool window icon uses contrasting foreground: "+theme.getName());
        check(defaults.getInt("Island.arc")==20&&defaults.getInt("Island.arc.compact")==16,"Native geometry");
        check(color(defaults,"Island.borderColor").equals(color(defaults,"ToolWindow.background")),"Panel edge");
        // Stock Islands Dark separates islands from the frame at about 1.18:1.
        check(contrast(color(defaults,"ToolWindow.background"),color(defaults,"MainWindow.background"))>=1.15,"Panel separation");
        check(contrast(color(defaults,"EditorTabs.underlinedTabBackground"),color(defaults,"EditorTabs.underlinedTabForeground"))>=4.5,"Tabs");
        check(contrast(color(defaults,"Button.default.startBackground"),color(defaults,"Button.default.foreground"))>=4.5,"Buttons");
        check(contrast(color(defaults,"ToolWindow.Button.selectedBackground"),color(defaults,"ToolWindow.Button.selectedForeground"))>=4.5,"Selected tool windows: "+theme.getName());
        // Filled status controls (run/stop, plugin restart) use palette hues, not Islands green/red.
        check(color(defaults,"RunWidget.runningBackground").equals(palette.get("text-success"))
              && color(defaults,"RunWidget.stopBackground").equals(palette.get("text-error"))
              && color(defaults,"Plugins.Button.installFillBackground").equals(palette.get("text-success")),
              "Status controls follow palette: "+theme.getName());
        for (String[] pair : new String[][]{{"Plugins.Button.installFillBackground","Plugins.Button.installFillForeground"},
                                            {"RunWidget.runningBackground","RunWidget.runningIconColor"},
                                            {"RunWidget.stopBackground","RunWidget.runningIconColor"}})
          check(contrast(color(defaults,pair[0]),color(defaults,pair[1]))>=4.5,"Status control readability: "+theme.getName()+" / "+pair[0]);
        var islandsPalette = BEANS.get(THEMES.get(isLight ? "Islands Light" : "Islands Dark")).colorMap.map;
        // The near-white 130-160 steps carry almost no hue and may coincide.
        for (var entry : islandsPalette.entrySet())
          if (entry.getKey().matches("(gray|blue|green|red|yellow|orange|purple|teal)-([1-9]0|1[0-2]0)"))
            check(!entry.getValue().equals(palette.get(entry.getKey())),"Islands color ramp follows palette: "+theme.getName()+" / "+entry.getKey());
        check(contrast(palette.get("text-muted"),palette.get("surface"))>=4.5,"Muted text: "+theme.getName());
        // JetBrains' brand blue and its navy tints must not leak through the palette.
        // Darcula's grays and its navy tab tints must not show through either. Lowercase
        // keys are Swing's system colors, which IntelliJ components don't paint with.
        var leaks = new TreeSet<String>();
        for (Object key : Collections.list(defaults.keys())) {
          if (!(key instanceof String name) || name.matches(VENDOR_KEYS)) continue;
          if (!(defaults.get(key) instanceof Color value)) continue;
          String hex = String.format("%06x", value.getRGB() & 0xffffff);
          if (JETBRAINS_COLORS.contains(hex) || ((isLight ? LIGHT_UI_COLORS : DARCULA_UI_COLORS).contains(hex) && Character.isUpperCase(name.charAt(0))))
            leaks.add(name + "=#" + hex);
        }
        check(leaks.isEmpty(), "JetBrains colors instead of palette: " + theme.getName() + " / " + leaks);
        // Ordinary buttons are filled so they read as buttons, not empty frames.
        check(color(defaults,"Button.startBackground").getAlpha()==255
              && !color(defaults,"Button.startBackground").equals(color(defaults,"Panel.background")),"Filled buttons: "+theme.getName());
        check(contrast(color(defaults,"Button.startBorderColor"),color(defaults,"Panel.background"))>=2.5,"Button borders: "+theme.getName());
        check(contrast(color(defaults,"SegmentedButton.selectedButtonColor"),color(defaults,"Panel.background"))>=1.3,"Selected segment visible: "+theme.getName());
        check(contrast(color(defaults,"SearchEverywhere.Tab.selectedForeground"),color(defaults,"SearchEverywhere.Tab.selectedBackground"))>=4.5,"Search Everywhere tab: "+theme.getName());
        check(contrast(color(defaults,"Counter.foreground"),color(defaults,"Counter.background"))>=4.5,"Counter badges: "+theme.getName());
        // Islands Dark draws these with its white text-over-accent, which Emberkai makes dark for its bright accents.
        for (String[] pair : new String[][]{{"ParameterInfo.currentParameterForeground","ParameterInfo.background"},
                                            {"ParameterInfo.currentParameterForeground","ParameterInfo.currentOverloadBackground"},
                                            {"PresentationAssistant.Bright.Popup.foreground","PresentationAssistant.Bright.PopupBackground"},
                                            {"PresentationAssistant.Pale.Popup.foreground","PresentationAssistant.Pale.PopupBackground"},
                                            {"GotItTooltip.iconBorderColor","GotItTooltip.background"},
                                            {"ProgressBar.progressCounterForeground","ProgressBar.progressCounterBackground"},
                                            {"Plugins.tagForeground","Plugins.paidTagBackground"}})
          check(contrast(color(defaults,pair[0]),color(defaults,pair[1]))>=4.5,"Text on popups and tags: "+theme.getName()+" / "+pair[0]);
        // Secondary text also sits on the window frame, popups, and tooltips, not only on panels.
        for (String[] pair : new String[][]{{"StatusBar.Widget.foreground","StatusBar.background"},
                                            {"StatusBar.Breadcrumbs.foreground","StatusBar.background"},
                                            {"ToolWindow.Button.foreground","MainWindow.background"},
                                            {"MainWindow.Tab.foreground","MainWindow.Tab.background"},
                                            {"MenuItem.acceleratorForeground","MenuItem.background"},
                                            {"Popup.Advertiser.foreground","Popup.Advertiser.background"},
                                            {"CompletionPopup.Advertiser.foreground","CompletionPopup.Advertiser.background"},
                                            {"ParameterInfo.infoForeground","ParameterInfo.background"},
                                            {"ToolTip.infoForeground","ToolTip.background"},
                                            {"ToolTip.shortcutForeground","ToolTip.background"},
                                            {"SearchField.errorForeground","SearchField.errorBackground"},
                                            {"GotItTooltip.linkForeground","GotItTooltip.background"},
                                            {"Tooltip.Learning.linkForeground","Tooltip.Learning.background"},
                                            {"Bookmark.MnemonicAssigned.foreground","Bookmark.MnemonicAssigned.background"}})
          check(contrast(color(defaults,pair[0]),color(defaults,pair[1]))>=4.5,"Secondary text: "+theme.getName()+" / "+pair[0]);
        check(contrast(palette.get("popup-completion-match-text"),colors.get("LOOKUP_COLOR"))>=4.5,"Completion match: "+theme.getName());
        check(color(defaults,"Bookmark.iconBackground").equals(palette.get("accent")),"Bookmarks follow the accent: "+theme.getName());
        check(color(defaults,"Label.foreground").equals(palette.get("foreground")),"Labels use the palette's text color: "+theme.getName());
        if (isLight) {
          // IntelliJ Light's fixed grays and whites are too faint, or stand out, on warm paper.
          for (String[] pair : new String[][]{{"Plugins.SectionHeader.foreground","Plugins.SectionHeader.background"},
                                              {"Editor.foreground","Editor.background"},
                                              {"GotItTooltip.stepForeground","GotItTooltip.background"},
                                              {"Tooltip.Learning.codeForeground","Tooltip.Learning.background"},
                                              {"Bookmark.MnemonicCurrent.foreground","Bookmark.MnemonicCurrent.background"},
                                              {"ToggleButton.offForeground","ToggleButton.offBackground"}})
            check(contrast(color(defaults,pair[0]),color(defaults,pair[1]))>=4.5,"Light text: "+pair[0]);
          for (String key : List.of("Plugins.background","Tree.textBackground"))
            check(color(defaults,key).equals(color(defaults,"Panel.background")),"Paper background: "+key);
        }
        // The preselected completion item, before arrow keys focus the list. Stock Islands Dark reaches about 1.2:1.
        check(contrast(color(defaults,"CompletionPopup.selectionInactiveBackground"),colors.get("LOOKUP_COLOR"))>=1.2,"Completion selection visible: "+theme.getName());
        // Indeterminate progress animates between two colors; identical ones look like a frozen full bar.
        check(distance(color(defaults,"ProgressBar.indeterminateStartColor"),color(defaults,"ProgressBar.indeterminateEndColor"))>=40,"Indeterminate progress animates: "+theme.getName());
        check(contrast(color(defaults,"EditorPane.splitBorder"),color(defaults,"Editor.background"))>=1.25,"Split editors have a divider: "+theme.getName());
        // Non-project and test files get these colors by default, on whole rows and tabs.
        for (String key : List.of("FileColor.Yellow","FileColor.Green"))
          check(contrast(color(defaults,key),color(defaults,"Tree.background"))<=1.25
                && distance(color(defaults,key),color(defaults,"Tree.selectionBackground"))>=30,"Default file colors stay subtle and differ from the selection: "+theme.getName()+" / "+key);
        for (String prefix : List.of("ScrollBar.","ScrollBar.Mac.","ScrollBar.Transparent.","ScrollBar.Mac.Transparent."))
          check(!colors.get(prefix+"hoverThumbColor").equals(colors.get(prefix+"thumbColor")),"Editor scrollbar reacts to hover: "+theme.getName()+" / "+prefix);
        // The match highlight in Search Everywhere and trees is the accent at 60% over the surface.
        Color accent=palette.get("accent"), surface=palette.get("surface");
        Color match=new Color((accent.getRed()*6+surface.getRed()*4)/10,(accent.getGreen()*6+surface.getGreen()*4)/10,(accent.getBlue()*6+surface.getBlue()*4)/10);
        for (String key : List.of("SearchMatch.startBackground","SearchMatch.endBackground"))
          check(distance(color(defaults,key),match)<=6,"Search match follows the accent: "+theme.getName()+" / "+key);
        // Icon badges, like the update dot on the settings gear, fall back to JetBrains blue when unset.
        for (String key : List.of("IconBadge.infoBackground","IconBadge.newUiBackground"))
          check(color(defaults,key).equals(palette.get("accent")),"Icon badges follow the accent: "+theme.getName()+" / "+key);
        // Popups, menus, and balloons need an edge against the editor and each other.
        for (String[] pair : new String[][]{{"Popup.borderColor","Popup.background"},{"Menu.borderColor","PopupMenu.background"},{"Notification.borderColor","Notification.background"}})
          check(contrast(color(defaults,pair[0]),color(defaults,pair[1]))>=1.5,"Popup edges: "+theme.getName()+" / "+pair[0]);
        // Links and focus rings use the accent; they must not read as errors or warnings.
        if (isAccent)
          for (String status : List.of("text-error", "text-warning"))
            check(distance(palette.get("accent"), palette.get(status)) >= 40, "Accent must differ from "+status+": "+theme.getName());
        islandThemes++;
      }
      if(isContrast) {
        double comments=contrast(attrs.get("DEFAULT_LINE_COMMENT").getForegroundColor(),background);
        double gutter=contrast(colors.get("LINE_NUMBERS_COLOR"),background);
        check(comments>=5.5&&gutter>=5.5,"Contrast comments/gutter: "+theme.getName());
        for (String key : PUNCTUATION)
          if (attrs.get(key).getForegroundColor() != null)
            check(contrast(attrs.get(key).getForegroundColor(),background)>=comments,"Punctuation must not be dimmer than comments: "+theme.getName()+" / "+key);
        check(contrast(color(defaults,"Label.infoForeground"),color(defaults,"Panel.background"))>=4.5,"Secondary text");
        if(defaults.getInt("Islands")==1) {
          check(contrast(color(defaults,"StatusBar.Widget.foreground"),color(defaults,"StatusBar.background"))>=4.5,"Status labels");
          check(contrast(color(defaults,"ToolWindow.Button.foreground"),color(defaults,"MainWindow.background"))>=4.5,"Tool window labels");
        }
        for(String color:ansi) check(contrast(attrs.get("CONSOLE_"+color+"_OUTPUT").getForegroundColor(),background)>=4.5,"ANSI contrast: "+color);
        System.out.printf("%s: comments %.2f:1, gutter %.2f:1; ANSI/diff/UI readability OK%n",theme.getName(),comments,gutter);
        contrastThemes++;
      }
      if(isLight) lightThemes++;
      if(isAccent) {
        check(!theme.getEditorSchemeId().contains("contrast"),"Accent keeps original syntax scheme");
        accentThemes++;
      }
    }
    int noItalics=0, semanticRanges=0;
    var parentKeys = new TreeMap<String,Map<String,String>>();
    try(var schemePaths=Files.list(RESOURCES.resolve("schemes"))) {
      var files = schemePaths.filter(p->p.getFileName().toString().endsWith(".xml")).toList();
      Set<String> actualPaths = new HashSet<>(files.stream().map(p -> RESOURCES.relativize(p).toString().replace('\\', '/')).toList());
      check(actualPaths.equals(bundledSchemes.keySet()), "Unregistered or missing editor schemes");
      for(Path path:files) {
        checkSemanticRange(path);
        semanticRanges++;
        // Colors and keys inherited from the themes Emberkai was adapted from
        // (Darcula, Material Theme, Rainbow Brackets, Markdown Navigator).
        var root = xml(path);
        for (var entry : schemeColors(root).entrySet())
          check(!FOREIGN_COLORS.contains(String.format("%06x", entry.getValue().getRGB() & 0xffffff)),
                "Scheme color must come from the palette: " + path + " / " + entry.getKey());
        // Text drawn straight on the editor must stay readable; only placeholders that
        // IntelliJ shows on hover are meant to be invisible. Light Contrast meets WCAG AA throughout.
        var schemeAttrs = attributes(root);
        Color editor = schemeAttrs.get("TEXT").getBackgroundColor();
        double textContrast = path.getFileName().toString().startsWith("emberkai-light-contrast") ? 4.5 : 3;
        for (var entry : schemeAttrs.entrySet()) {
          var value = entry.getValue();
          if (value.getForegroundColor() == null || value.getBackgroundColor() != null
              || entry.getKey().matches("INVISIBLE_INLAY_BUTTON|COMPOSE_INVISIBLE_PORT_BUTTON")) continue;
          check(contrast(value.getForegroundColor(), editor) >= textContrast,
                "Editor text contrast below " + textContrast + ":1: " + path + " / " + entry.getKey());
        }
        // Folded code and inlay hints are read on their own chips.
        for (String key : List.of("FOLDED_TEXT_ATTRIBUTES", "INLAY_DEFAULT", "PROPERTIES.INVALID_STRING_ESCAPE"))
          check(contrast(schemeAttrs.get(key).getForegroundColor(), schemeAttrs.get(key).getBackgroundColor()) >= 4.5,
                "Text on chips below 4.5:1: " + path + " / " + key);
        check(contrast(colors(root).get("LINE_NUMBERS_COLOR"), editor) >= 3.5, "Line numbers below 3.5:1: " + path);
        // Light Contrast is generated from Light, so checking Light covers both.
        if (path.getFileName().toString().matches("emberkai-light(-no-italics)?\\.xml")) {
          var darkAttrs = attributes(xml(path.resolveSibling(path.getFileName().toString().replace("-light", ""))));
          for (String role : SYNTAX_ROLES)
            for (var entry : darkAttrs.entrySet()) {
              var value = schemeAttrs.get(entry.getKey());
              if (value == null || value.getForegroundColor() == null || value.getBackgroundColor() != null
                  || entry.getKey().startsWith("RAINBOW_COLOR")
                  || !darkAttrs.get(role).getForegroundColor().equals(entry.getValue().getForegroundColor())) continue;
              check(value.getForegroundColor().equals(schemeAttrs.get(role).getForegroundColor()),
                    "Light must keep the dark scheme's color role: " + path + " / " + entry.getKey() + " like " + role);
            }
        }
        // Ignored files are dimmed in the Project view and Changes lists, but must stay readable.
        var schemeColors = colors(root);
        for (String key : List.of("FILESTATUS_IDEA_FILESTATUS_IGNORED", "FILESTATUS_IGNORE.PROJECT_VIEW.IGNORED"))
          check(contrast(schemeColors.get(key), editor) >= 3, "Ignored file contrast below 3:1: " + path + " / " + key);
        // Parameter hints sit inside code and must stay quieter than it.
        var hint = schemeAttrs.get("INLINE_PARAMETER_HINT");
        check(contrast(hint.getForegroundColor(), hint.getBackgroundColor()) >= 4.5
              && !hint.getForegroundColor().equals(schemeAttrs.get("TEXT").getForegroundColor()),
              "Parameter hints readable and quieter than code: " + path);
        // Find results, usages, and breakpoints must show in the scrollbar, and
        // write usages must differ from read usages.
        for (String key : List.of("TEXT_SEARCH_RESULT_ATTRIBUTES", "SEARCH_RESULT_ATTRIBUTES", "WRITE_SEARCH_RESULT_ATTRIBUTES", "BREAKPOINT_ATTRIBUTES"))
          check(schemeAttrs.get(key).getErrorStripeColor() != null && contrast(schemeAttrs.get(key).getBackgroundColor(), editor) >= 1.25,
                "Highlight needs a visible background and scrollbar mark: " + path + " / " + key);
        check(distance(schemeAttrs.get("SEARCH_RESULT_ATTRIBUTES").getBackgroundColor(),
                       schemeAttrs.get("WRITE_SEARCH_RESULT_ATTRIBUTES").getBackgroundColor()) >= 30, "Write usages must differ from read usages: " + path);
        // The identifier under the caret changes constantly; mark it with a soft fill, not a bright box.
        for (String key : List.of("IDENTIFIER_UNDER_CARET_ATTRIBUTES", "WRITE_IDENTIFIER_UNDER_CARET_ATTRIBUTES"))
          check(schemeAttrs.get(key).getBackgroundColor() != null && contrast(schemeAttrs.get(key).getBackgroundColor(), editor) >= 1.1,
                "Identifier under the caret needs a fill: " + path + " / " + key);
        check(schemeAttrs.get("RUNTIME_ERROR").getEffectColor() != null, "Runtime errors need a visible underline: " + path);
        // With Accessibility > "Adjust colors for red-green vision deficiency" on, added, modified, and
        // deleted changes must stay apart as seen with that deficiency, and diff text must stay readable.
        for (var deficiency : DEFICIENCIES.entrySet()) {
          var seenColors = colors(root, deficiency.getKey());
          var seenAttrs = attributes(root, deficiency.getKey());
          var matrix = deficiency.getValue();
          var groups = new LinkedHashMap<String,Object[]>();
          groups.put("gutter", new Object[]{8.0, seenColors.get("ADDED_LINES_COLOR"), seenColors.get("MODIFIED_LINES_COLOR"), seenColors.get("DELETED_LINES_COLOR")});
          groups.put("file status", new Object[]{8.0, seenColors.get("FILESTATUS_ADDED"), seenColors.get("FILESTATUS_MODIFIED"), seenColors.get("FILESTATUS_IDEA_FILESTATUS_MERGED_WITH_CONFLICTS")});
          groups.put("diff", new Object[]{3.0, seenAttrs.get("DIFF_INSERTED").getBackgroundColor(), seenAttrs.get("DIFF_MODIFIED").getBackgroundColor(), seenAttrs.get("DIFF_DELETED").getBackgroundColor()});
          for (var group : groups.entrySet())
            for (int i = 1; i < 4; i++)
              for (int j = i + 1; j < 4; j++)
                check(seenDistance((Color)group.getValue()[i], (Color)group.getValue()[j], matrix) >= (double)group.getValue()[0],
                      "Changes stay apart with " + deficiency.getKey() + ": " + path + " / " + group.getKey() + " " + i + "-" + j);
          check(seenDistance(seenAttrs.get("DIFF_INSERTED").getBackgroundColor(), seenAttrs.get("DIFF_DELETED").getBackgroundColor(), matrix) >= 5,
                "Inserted and deleted lines stay apart with " + deficiency.getKey() + ": " + path);
          for (String key : List.of("DIFF_INSERTED", "DIFF_DELETED", "DIFF_MODIFIED", "DIFF_CONFLICT"))
            check(contrast(seenAttrs.get(key).getBackgroundColor(), seenAttrs.get("TEXT").getForegroundColor()) >= 4.5,
                  "Diff readability with " + deficiency.getKey() + ": " + path + " / " + key);
          check(seenColors.get("MODIFIED_LINES_COLOR").equals(seenAttrs.get("DIFF_MODIFIED").getErrorStripeColor()),
                "Matching diff/gutter color with " + deficiency.getKey() + ": " + path);
        }
        // Both settings give the same alternate, as in IntelliJ's own schemes.
        var withAlternates = new ArrayList<org.jdom.Element>(root.getChild("colors").getChildren("option"));
        for (var option : root.getChild("attributes").getChildren("option"))
          if (option.getChild("value") != null) withAlternates.addAll(option.getChild("value").getChildren("option"));
        for (var element : withAlternates)
          check(Objects.equals(element.getAttributeValue("deuteranopia"), element.getAttributeValue("protanopia")),
                "Matching deuteranopia and protanopia colors: " + path + " / " + element.getAttributeValue("name"));
        // Dimmed code must not read as a comment.
        Color comment = schemeAttrs.get("DEFAULT_LINE_COMMENT").getForegroundColor();
        for (String key : List.of("NOT_USED_ELEMENT_ATTRIBUTES", "DEPRECATED_ATTRIBUTES"))
          check(distance(schemeAttrs.get(key).getForegroundColor(), comment) >= 30, "Dimmed code must differ from comments: " + path + " / " + key);
        for (var section : List.of("colors", "attributes"))
          for (var option : root.getChild(section).getChildren("option"))
            check(!option.getAttributeValue("name").matches("MT_.*|MARKDOWN_NAVIGATOR\\..*"),
                  "Unused plugin key: " + path + " / " + option.getAttributeValue("name"));
        // Rainbow Brackets adds ten levels per bracket kind, and for indent guides, to Darcula and
        // Default. It is not bundled, so the base scheme check below cannot see these keys.
        var syntax = new HashSet<Color>();
        schemeAttrs.forEach((key, value) -> { if (key.startsWith("DEFAULT_") && value.getForegroundColor() != null) syntax.add(value.getForegroundColor()); });
        for (String kind : List.of("ROUND_BRACKETS", "SQUARE_BRACKETS", "SQUIGGLY_BRACKETS", "ANGLE_BRACKETS", "INDENT_GUIDES")) {
          for (int level = 0; level < 10; level++) {
            var value = schemeAttrs.get(kind + "_RAINBOW_COLOR" + level);
            check(value != null && syntax.contains(value.getForegroundColor()),
                  "Rainbow Brackets level uses a syntax color: " + path + " / " + kind + level);
            if (level > 0)
              check(!value.getForegroundColor().equals(schemeAttrs.get(kind + "_RAINBOW_COLOR" + (level - 1)).getForegroundColor()),
                    "Adjacent Rainbow Brackets levels differ: " + path + " / " + kind + level);
          }
        }
        // A key either copies its role's attributes or, where the role is its own fallback, inherits it.
        for (var role : LANGUAGE_ROLES.entrySet()) {
          var option = root.getChild("attributes").getChildren("option").stream()
            .filter(o -> role.getKey().equals(o.getAttributeValue("name"))).findFirst();
          check(option.isPresent(), "Language key has a color: " + path + " / " + role.getKey());
          if (role.getValue().equals(option.get().getAttributeValue("baseAttributes"))) continue;
          check(schemeAttrs.get(role.getValue()).equals(schemeAttrs.get(role.getKey())),
                "Language key matches " + role.getValue() + ": " + path + " / " + role.getKey());
        }
        var defined = new HashSet<String>();
        for (var section : List.of("colors", "attributes"))
          for (var option : root.getChild(section).getChildren("option")) defined.add(option.getAttributeValue("name"));
        String parent = root.getAttributeValue("parent_scheme");
        check(parent.equals(path.getFileName().toString().contains("-light") ? "Default" : "Darcula"), "Base scheme: " + path);
        if (!parentKeys.containsKey(parent)) parentKeys.put(parent, parentColoredKeys(Path.of(args[1]), parent));
        var inherited = new TreeMap<>(parentKeys.get(parent));
        inherited.keySet().removeAll(defined);
        inherited.remove("CONSOLE_OUTPUT"); // Deliberately inherited; see the console background check.
        check(inherited.isEmpty(), parent + " colors inherited instead of the palette: " + path + " / " + inherited);
        if (!path.getFileName().toString().endsWith("-no-italics.xml")) continue;
        var regular = xml(path.resolveSibling(path.getFileName().toString().replace("-no-italics", "")));
        var plain = xml(path);
        check(colors(regular).equals(colors(plain)), "No Italics colors: " + path);
        var expected = attributes(regular);
        expected.values().forEach(a -> a.setFontType(a.getFontType() & ~2));
        var actual = attributes(plain);
        for (var entry : expected.entrySet()) {
          var value = actual.get(entry.getKey());
          check(entry.getValue().equals(value), "No Italics mismatch: " + path + " / " + entry.getKey() + " expected " + entry.getValue() + " got " + value);
        }
        check(expected.keySet().equals(actual.keySet()), "No Italics attribute keys: " + path);
        noItalics++;
      }
    }
    check(PROVIDERS.size()==7&&contrastThemes==2&&accentThemes==3&&lightThemes==2&&islandThemes==7&&noItalics==4&&semanticRanges==8,"Complete preset matrix");
    System.out.printf("Validated %d inheritance chains, %d Contrast themes, %d accent themes, %d Light themes, and %d No Italics schemes.%n",PROVIDERS.size(),contrastThemes,accentThemes,lightThemes,noItalics);
    System.out.printf("Validated %d opt-in semantic ranges, including all 21 interpolated colors per scheme.%n",semanticRanges);
    System.out.printf("Validated normal and selected Symbols SVG fill and stroke colors in all %d presets.%n",PROVIDERS.size());
    System.out.printf("Validated %d explicitly bundled editor schemes for theme reloads.%n",bundledSchemes.size());
    for (var entry : parentKeys.entrySet())
      System.out.printf("Validated that no scheme inherits any of %d %s and bundled plugin colors.%n",entry.getValue().size(),entry.getKey());
  }
}
