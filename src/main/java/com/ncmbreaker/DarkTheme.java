package com.ncmbreaker;

import com.formdev.flatlaf.FlatDarkLaf;
import javax.swing.UIManager;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.FontUIResource;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.util.Set;

public final class DarkTheme {
    public static final Color WINDOW = new Color(0x11, 0x13, 0x18);
    public static final Color CHROME = new Color(0x16, 0x19, 0x20);
    public static final Color TITLE_BAR = CHROME;
    public static final Color SURFACE = new Color(0x1A, 0x1D, 0x24);
    public static final Color SURFACE_SOFT = new Color(0x14, 0x17, 0x1D);
    public static final Color ELEVATED = new Color(0x22, 0x26, 0x30);
    public static final Color HOVER = new Color(0x2A, 0x2F, 0x3B);
    public static final Color BORDER_SUBTLE = new Color(0x26, 0x2B, 0x35);
    public static final Color BORDER = new Color(0x34, 0x3B, 0x48);
    public static final Color TEXT = new Color(0xEC, 0xEF, 0xF4);
    public static final Color MUTED = new Color(0x8B, 0x93, 0xA2);
    public static final Color DISABLED = new Color(0x59, 0x61, 0x70);
    public static final Color PRIMARY = new Color(0x5E, 0x6A, 0xD2);
    public static final Color PRIMARY_HOVER = new Color(0x6E, 0x7A, 0xE2);
    public static final Color PRIMARY_PRESSED = new Color(0x4E, 0x5A, 0xC0);
    public static final Color PRIMARY_TEXT = Color.WHITE;
    public static final Color SELECTION = new Color(0x23, 0x29, 0x46);
    public static final Color SELECTION_BORDER = new Color(0x3A, 0x43, 0x70);
    public static final Color SUCCESS = new Color(0x3F, 0xB9, 0x50);
    public static final Color SUCCESS_BG = new Color(0x18, 0x2E, 0x22);
    public static final Color WARNING = new Color(0xD2, 0x99, 0x22);
    public static final Color WARNING_BG = new Color(0x2E, 0x25, 0x15);
    public static final Color DANGER = new Color(0xF8, 0x51, 0x49);
    public static final Color DANGER_BG = new Color(0x32, 0x1C, 0x1E);

    private DarkTheme() {
    }

    public static void install() {
        System.setProperty("flatlaf.useWindowDecorations", "true");
        System.setProperty("flatlaf.menuBarEmbedded", "true");
        if (!FlatDarkLaf.setup()) {
            throw new IllegalStateException("无法初始化 FlatLaf 暗色外观");
        }

        var defaults = UIManager.getDefaults();
        defaults.put("Component.arc", 8);
        defaults.put("Button.arc", 8);
        defaults.put("TextComponent.arc", 8);
        defaults.put("CheckBox.arc", 5);
        defaults.put("ProgressBar.arc", 6);
        defaults.put("PopupMenu.borderCornerRadius", 8);
        defaults.put("ScrollBar.thumbArc", 999);
        defaults.put("ScrollBar.width", 8);
        defaults.put("ScrollBar.thumbInsets", new Insets(2, 2, 2, 2));
        defaults.put("Component.focusWidth", 1);
        defaults.put("Component.innerFocusWidth", 0);
        defaults.put("Button.innerFocusWidth", 0);
        defaults.put("Table.intercellSpacing", new Dimension(0, 0));
        defaults.put("Table.showHorizontalLines", true);
        defaults.put("Table.showVerticalLines", false);
        defaults.put("TableHeader.height", 36);
        defaults.put("TableHeader.cellMargins", new Insets(0, 10, 0, 10));
        defaults.put("PopupMenu.borderInsets", new Insets(5, 5, 5, 5));
        defaults.put("MenuItem.selectionArc", 6);
        defaults.put("MenuItem.selectionInsets", new Insets(0, 4, 0, 4));
        defaults.put("CheckBoxMenuItem.selectionArc", 6);
        defaults.put("CheckBoxMenuItem.selectionInsets", new Insets(0, 4, 0, 4));
        defaults.put("TitlePane.unifiedBackground", true);

        putColor("Component.focusColor", PRIMARY);
        putColor("Component.focusedBorderColor", PRIMARY);
        putColor("Component.borderColor", BORDER);
        putColor("Component.disabledBorderColor", BORDER_SUBTLE);
        putColor("Panel.background", WINDOW);
        putColor("Viewport.background", WINDOW);
        putColor("ScrollPane.background", WINDOW);
        putColor("Dialog.background", WINDOW);
        putColor("OptionPane.background", SURFACE);
        putColor("OptionPane.messageForeground", TEXT);

        putColor("TitlePane.background", CHROME);
        putColor("TitlePane.inactiveBackground", CHROME);
        putColor("TitlePane.foreground", TEXT);
        putColor("TitlePane.inactiveForeground", MUTED);
        putColor("TitlePane.borderColor", BORDER_SUBTLE);

        putColor("Label.foreground", TEXT);
        putColor("Label.disabledForeground", DISABLED);

        putColor("Button.background", ELEVATED);
        putColor("Button.foreground", TEXT);
        putColor("Button.hoverBackground", HOVER);
        putColor("Button.pressedBackground", BORDER);
        putColor("Button.disabledBackground", SURFACE);
        putColor("Button.disabledText", DISABLED);
        putColor("Button.borderColor", BORDER);
        putColor("Button.disabledBorderColor", BORDER_SUBTLE);
        putColor("Button.focusedBorderColor", PRIMARY);
        putColor("Button.default.background", PRIMARY);
        putColor("Button.default.foreground", PRIMARY_TEXT);
        putColor("Button.default.hoverBackground", PRIMARY_HOVER);
        putColor("Button.default.pressedBackground", PRIMARY_PRESSED);
        putColor("Button.default.borderColor", PRIMARY);
        putColor("Button.default.focusedBorderColor", PRIMARY_HOVER);

        putColor("ToggleButton.background", ELEVATED);
        putColor("ToggleButton.foreground", MUTED);
        putColor("ToggleButton.selectedBackground", SELECTION);
        putColor("ToggleButton.selectedForeground", TEXT);
        putColor("ToggleButton.hoverBackground", HOVER);

        putColor("CheckBox.foreground", TEXT);
        putColor("CheckBox.disabledText", DISABLED);
        putColor("CheckBox.icon.background", ELEVATED);
        putColor("CheckBox.icon.borderColor", BORDER);
        putColor("CheckBox.icon.selectedBackground", PRIMARY);
        putColor("CheckBox.icon.selectedBorderColor", PRIMARY);
        putColor("CheckBox.icon.checkmarkColor", Color.WHITE);
        putColor("CheckBox.icon.hoverBorderColor", PRIMARY_HOVER);
        putColor("CheckBox.icon.disabledBackground", SURFACE);
        putColor("CheckBox.icon.disabledBorderColor", BORDER_SUBTLE);
        putColor("CheckBox.icon.disabledCheckmarkColor", DISABLED);

        putColor("ComboBox.background", ELEVATED);
        putColor("ComboBox.foreground", TEXT);
        putColor("ComboBox.disabledBackground", SURFACE);
        putColor("ComboBox.disabledForeground", DISABLED);
        putColor("ComboBox.buttonBackground", ELEVATED);
        putColor("ComboBox.buttonEditableBackground", ELEVATED);
        putColor("ComboBox.buttonArrowColor", MUTED);
        putColor("ComboBox.buttonHoverArrowColor", TEXT);
        putColor("ComboBox.buttonDisabledArrowColor", DISABLED);
        putColor("ComboBox.popupBackground", ELEVATED);
        putColor("ComboBox.selectionBackground", SELECTION);
        putColor("ComboBox.selectionForeground", TEXT);

        putColor("TextField.background", ELEVATED);
        putColor("TextField.foreground", TEXT);
        putColor("TextField.caretForeground", TEXT);
        putColor("TextField.placeholderForeground", MUTED);
        putColor("TextField.inactiveForeground", MUTED);
        putColor("TextField.inactiveBackground", SURFACE);
        putColor("TextField.selectionBackground", PRIMARY);
        putColor("TextField.selectionForeground", Color.WHITE);

        putColor("FormattedTextField.background", ELEVATED);
        putColor("FormattedTextField.foreground", TEXT);
        putColor("FormattedTextField.caretForeground", TEXT);
        putColor("FormattedTextField.inactiveBackground", SURFACE);
        putColor("FormattedTextField.inactiveForeground", MUTED);

        putColor("Spinner.background", ELEVATED);
        putColor("Spinner.foreground", TEXT);
        putColor("Spinner.buttonBackground", ELEVATED);
        putColor("Spinner.buttonArrowColor", MUTED);
        putColor("Spinner.buttonHoverArrowColor", TEXT);

        putColor("TextArea.background", SURFACE);
        putColor("TextArea.foreground", TEXT);
        putColor("TextArea.caretForeground", TEXT);
        putColor("TextArea.inactiveForeground", MUTED);
        putColor("TextArea.selectionBackground", SELECTION);
        putColor("TextArea.selectionForeground", TEXT);

        putColor("Table.background", SURFACE);
        putColor("Table.foreground", TEXT);
        putColor("Table.gridColor", BORDER_SUBTLE);
        putColor("Table.selectionBackground", SELECTION);
        putColor("Table.selectionForeground", TEXT);
        putColor("Table.selectionInactiveBackground", SELECTION);
        putColor("Table.selectionInactiveForeground", TEXT);
        putColor("Table.cellFocusColor", new Color(0, 0, 0, 0));

        putColor("TableHeader.background", SURFACE_SOFT);
        putColor("TableHeader.foreground", MUTED);
        putColor("TableHeader.bottomSeparatorColor", BORDER_SUBTLE);
        putColor("TableHeader.separatorColor", new Color(0, 0, 0, 0));

        putColor("List.background", CHROME);
        putColor("List.foreground", TEXT);
        putColor("List.selectionBackground", SELECTION);
        putColor("List.selectionForeground", TEXT);
        putColor("List.selectionInactiveBackground", SELECTION);
        putColor("List.selectionInactiveForeground", TEXT);
        putColor("List.cellFocusColor", new Color(0, 0, 0, 0));

        putColor("ScrollBar.background", WINDOW);
        putColor("ScrollBar.track", WINDOW);
        putColor("ScrollBar.thumb", BORDER);
        putColor("ScrollBar.hoverThumbColor", MUTED);

        putColor("ProgressBar.background", ELEVATED);
        putColor("ProgressBar.foreground", PRIMARY);
        putColor("ProgressBar.selectionBackground", TEXT);
        putColor("ProgressBar.selectionForeground", Color.WHITE);

        putColor("PopupMenu.background", ELEVATED);
        putColor("PopupMenu.borderColor", BORDER);
        putColor("MenuItem.background", ELEVATED);
        putColor("MenuItem.foreground", TEXT);
        putColor("MenuItem.selectionBackground", SELECTION);
        putColor("MenuItem.selectionForeground", TEXT);
        putColor("MenuItem.disabledForeground", DISABLED);
        putColor("CheckBoxMenuItem.background", ELEVATED);
        putColor("CheckBoxMenuItem.foreground", TEXT);
        putColor("CheckBoxMenuItem.selectionBackground", SELECTION);
        putColor("CheckBoxMenuItem.selectionForeground", TEXT);
        putColor("Separator.foreground", BORDER_SUBTLE);
        putColor("ToolTip.background", ELEVATED);
        putColor("ToolTip.foreground", TEXT);
        putColor("TabbedPane.background", WINDOW);
        putColor("TabbedPane.tabAreaBackground", CHROME);
        putColor("TabbedPane.underlineColor", PRIMARY);
        putColor("TabbedPane.inactiveUnderlineColor", PRIMARY);
        putColor("TabbedPane.contentAreaColor", BORDER_SUBTLE);
        putColor("nimbusAlertYellow", WARNING);

        var font = new FontUIResource(resolveBaseFont());
        for (var key : Set.copyOf(defaults.keySet())) {
            if (key.toString().endsWith(".font")) {
                defaults.put(key, font);
            }
        }
        defaults.put("defaultFont", font);
    }

    private static Font resolveBaseFont() {
        var families = Set.of(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames());
        for (var candidate : new String[]{"Microsoft YaHei UI", "PingFang SC", "Noto Sans CJK SC", "Segoe UI"}) {
            if (families.contains(candidate)) {
                var font = new Font(candidate, Font.PLAIN, 13);
                if (font.canDisplayUpTo("中文日文かな") < 0) {
                    return font;
                }
            }
        }
        return new Font(Font.DIALOG, Font.PLAIN, 13);
    }

    private static void putColor(String key, Color color) {
        UIManager.put(key, new ColorUIResource(color));
    }
}
