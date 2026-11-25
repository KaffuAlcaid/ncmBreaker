package com.ncmbreaker.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.ncmbreaker.DarkTheme;
import javax.swing.*;
import javax.swing.plaf.basic.BasicTabbedPaneUI;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

public final class WorkspaceTabs extends JTabbedPane {
    private final JPanel navStrip = new JPanel(new FlowLayout(FlowLayout.CENTER, 4, 0));
    private final ButtonGroup navGroup = new ButtonGroup();
    private final List<JToggleButton> navButtons = new ArrayList<>();
    private final UiStyle.PillLabel taskBadge = new UiStyle.PillLabel("", Color.WHITE, DarkTheme.PRIMARY);
    private boolean syncing;

    public WorkspaceTabs() {
        setOpaque(true);
        setBackground(DarkTheme.WINDOW);
        setBorder(BorderFactory.createEmptyBorder());
        setUI(new BasicTabbedPaneUI() {
            @Override protected int calculateTabAreaHeight(int placement, int runCount, int maxTabHeight) { return 0; }
            @Override protected void paintTabArea(Graphics g, int placement, int selectedIndex) { }
            @Override protected void paintContentBorder(Graphics g, int placement, int selectedIndex) { }
        });

        navStrip.setOpaque(true);
        navStrip.setBorder(BorderFactory.createEmptyBorder(3, 4, 3, 4));
        navStrip.putClientProperty(FlatClientProperties.STYLE,
                "arc: 10; background: #111318; border: 1,1,1,1,#262B35");
        taskBadge.setVisible(false);

        addChangeListener(event -> syncSelection());
    }

    @Override
    public void addTab(String title, Component component) {
        super.addTab(title, component);
        int index = getTabCount() - 1;
        var button = new JToggleButton(title);
        button.putClientProperty("html.disable", Boolean.TRUE);
        button.setFocusPainted(false);
        button.setFont(button.getFont().deriveFont(13.5f));
        button.setMargin(new Insets(5, 14, 5, 14));
        button.addActionListener(event -> {
            if (!syncing && index < getTabCount()) {
                setSelectedIndex(index);
            }
        });
        navGroup.add(button);
        navButtons.add(button);

        if (index == 2) {
            var tasksContainer = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
            tasksContainer.setOpaque(false);
            tasksContainer.add(button);
            tasksContainer.add(taskBadge);
            navStrip.add(tasksContainer);
        } else {
            navStrip.add(button);
        }
        syncSelection();
    }

    public JComponent navBar() {
        return navStrip;
    }

    public void setTaskCount(int count) {
        if (count <= 0) {
            taskBadge.setText("");
            taskBadge.setVisible(false);
        } else {
            taskBadge.setText(Integer.toString(count));
            taskBadge.setVisible(true);
        }
        navStrip.revalidate();
        navStrip.repaint();
    }

    private void syncSelection() {
        syncing = true;
        try {
            int selected = getSelectedIndex();
            for (int i = 0; i < navButtons.size(); i++) {
                var button = navButtons.get(i);
                boolean active = i == selected;
                button.setSelected(active);
                if (active) {
                    button.setOpaque(true);
                    button.putClientProperty(FlatClientProperties.BUTTON_TYPE, null);
                    button.putClientProperty(FlatClientProperties.STYLE,
                            "arc: 8; background: #232946; foreground: #ECEFF4; "
                            + "selectedBackground: #232946; selectedForeground: #ECEFF4; "
                            + "hoverBackground: #293052; borderColor: #3A4370; font: bold");
                } else {
                    button.setOpaque(false);
                    button.putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_BORDERLESS);
                    button.putClientProperty(FlatClientProperties.STYLE,
                            "arc: 8; background: #00000000; foreground: #8B93A2; "
                            + "hoverBackground: #222630");
                }
            }
        } finally {
            syncing = false;
        }
    }
}
