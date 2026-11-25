package com.ncmbreaker.ui.account;

import com.ncmbreaker.DarkTheme;
import com.ncmbreaker.netease.auth.LoginSession;
import com.ncmbreaker.ui.UiIcons;
import com.ncmbreaker.ui.UiStyle;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagLayout;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.Objects;
import java.util.function.Consumer;

public final class AccountPanel extends JPanel implements AutoCloseable {
    static final int QR_SIZE = 224;
    private static final int CARD_SIZE = 244;

    private final QrStage qr = new QrStage();
    private final JLabel status = centered("请使用网易云音乐 App 扫码");
    private final JLabel accountName = centered(" ");
    private final JLabel accountId = centered(" ");
    private final JButton primary = UiStyle.primaryButton("获取二维码");
    private final JButton secondary = UiStyle.button("取消");
    private final LoginController controller = new LoginController(this);
    private boolean saveWarning;
    private Consumer<LoginSession> sessionListener = session -> { };

    public void setSessionListener(Consumer<LoginSession> listener) {
        sessionListener = Objects.requireNonNull(listener);
    }

    void sessionChanged(LoginSession session) {
        sessionListener.accept(session);
    }

    public AccountPanel() {
        super(new GridBagLayout());
        setBackground(DarkTheme.WINDOW);

        var content = new JPanel();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setOpaque(false);
        content.setBorder(BorderFactory.createEmptyBorder(22, 32, 22, 32));

        var title = centered("网易云音乐扫码登录");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 17f));
        title.setForeground(DarkTheme.TEXT);
        content.add(title);
        content.add(Box.createVerticalStrut(18));

        qr.setName("login.qr");
        qr.setAlignmentX(Component.CENTER_ALIGNMENT);
        content.add(qr);
        content.add(Box.createVerticalStrut(14));

        status.setName("login.status");
        status.setForeground(DarkTheme.MUTED);
        status.setPreferredSize(new Dimension(340, 26));
        status.setMinimumSize(new Dimension(280, 26));
        status.setMaximumSize(new Dimension(360, 26));
        content.add(status);

        accountName.setFont(accountName.getFont().deriveFont(Font.BOLD, 15.5f));
        accountName.setForeground(DarkTheme.TEXT);
        accountName.setPreferredSize(new Dimension(340, 24));
        accountName.setMaximumSize(new Dimension(360, 24));

        accountId.setForeground(DarkTheme.MUTED);
        accountId.setFont(accountId.getFont().deriveFont(12f));
        accountId.setPreferredSize(new Dimension(340, 20));
        accountId.setMaximumSize(new Dimension(360, 20));

        content.add(accountName);
        content.add(accountId);
        content.add(Box.createVerticalStrut(12));

        var actions = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 0));
        actions.setOpaque(false);
        actions.setPreferredSize(new Dimension(340, 38));
        actions.setMaximumSize(new Dimension(360, 38));
        for (var button : new JButton[]{primary, secondary}) {
            button.setPreferredSize(new Dimension(124, 34));
            actions.add(button);
        }
        primary.setName("login.primary");
        secondary.setName("login.secondary");
        primary.addActionListener(event -> controller.primaryAction());
        secondary.addActionListener(event -> controller.cancelOrLogout());
        content.add(actions);
        add(content);
        showIdle();
    }

    public void activate() { controller.activate(); }
    public void restoreLogin() { controller.initialize(); }
    public void deactivate() { controller.deactivate(); }
    public void logout() { controller.cancelOrLogout(); }

    void showRestoring() {
        placeholder("正在恢复会话…");
        status.setText("正在验证已保存的登录状态");
        accountName.setVisible(false);
        accountId.setVisible(false);
        actions("恢复中…", false, false, "取消");
    }

    void showRestoreError(String message) {
        placeholder("会话恢复失败");
        status.setText(message);
        status.setToolTipText(message);
        actions("重试", true, true, "重新扫码");
    }

    void showForgetError() {
        placeholder("待扫码");
        accountName.setVisible(false);
        accountId.setVisible(false);
        status.setText("无法清除本地登录状态，请重试");
        actions("重试", true, false, "取消");
    }

    void showSaveWarning() {
        saveWarning = true;
        status.setText("已登录，但会话未能写入本地");
        status.setToolTipText("请检查程序所在目录的写入权限；下次启动需要重新扫码");
    }

    boolean hasSaveWarning() { return saveWarning; }

    void showIdle() {
        placeholder("点击下方获取二维码");
        status.setText("使用网易云音乐手机客户端扫码同步歌单");
        accountName.setVisible(false);
        accountId.setVisible(false);
        actions("获取二维码", true, false, "取消");
    }

    void showLoading() {
        placeholder("正在生成二维码…");
        status.setText("正在连接网易云音乐服务器");
        accountName.setVisible(false);
        accountId.setVisible(false);
        actions("获取中…", false, true, "取消");
    }

    void showQr(BufferedImage image) {
        qr.setVisible(true);
        qr.showImage(image);
        accountName.setVisible(false);
        accountId.setVisible(false);
        showWaiting();
        actions("刷新二维码", true, true, "取消");
    }

    void showWaiting() {
        status.setText("请打开网易云音乐 App 扫描二维码");
    }

    void showScanned() {
        status.setText("扫描成功，请在手机上点击确认登录");
    }

    void showVerifying() {
        placeholder("正在验证账号…");
        status.setText("正在同步账号资料");
        actions("验证中…", false, true, "取消");
    }

    void showAccount(LoginSession.Account account) {
        saveWarning = false;
        qr.setVisible(false);
        status.setText("登录成功");
        accountName.putClientProperty("html.disable", Boolean.TRUE);
        accountName.setText(account.nickname());
        accountName.setToolTipText(account.nickname());
        accountName.setVisible(true);
        accountId.setText("UID：" + account.userId());
        accountId.setVisible(true);
        actions("扫码登录", false, true, "退出登录");
        primary.setVisible(false);
    }

    void showExpired() {
        placeholder("二维码已过期");
        status.setText("请点击下方按钮重新获取二维码");
        actions("刷新二维码", true, false, "取消");
    }

    void showConnectionRetry() {
        status.setText("网络波动，正在自动重试…");
    }

    void showError(String message, boolean authorized) {
        placeholder("连接异常");
        status.setText(message);
        status.setToolTipText(message);
        actions(authorized ? "重新验证" : "重试", true, true, "取消");
    }

    private void placeholder(String badgeText) {
        qr.setVisible(true);
        qr.showPlaceholder(badgeText);
        status.setToolTipText(null);
    }

    private void actions(String text, boolean enabled, boolean secondaryVisible, String secondaryText) {
        primary.setVisible(true);
        primary.setText(text);
        primary.setEnabled(enabled);
        secondary.setText(secondaryText);
        secondary.setVisible(secondaryVisible);
    }

    private static JLabel centered(String text) {
        var label = new JLabel(text, SwingConstants.CENTER);
        label.setAlignmentX(Component.CENTER_ALIGNMENT);
        return label;
    }

    private static final class QrStage extends JPanel {
        private BufferedImage qrImage;
        private final JLabel iconLabel = new JLabel(UiIcons.loginPrompt(48), SwingConstants.CENTER);
        private final JLabel stateText = new JLabel("", SwingConstants.CENTER);

        QrStage() {
            super(new GridBagLayout());
            setOpaque(false);
            var size = new Dimension(CARD_SIZE, CARD_SIZE);
            setPreferredSize(size);
            setMinimumSize(size);
            setMaximumSize(size);

            var inner = new JPanel();
            inner.setOpaque(false);
            inner.setLayout(new BoxLayout(inner, BoxLayout.Y_AXIS));
            iconLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
            stateText.setAlignmentX(Component.CENTER_ALIGNMENT);
            stateText.setForeground(DarkTheme.TEXT);
            stateText.setFont(stateText.getFont().deriveFont(Font.BOLD, 13f));
            stateText.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 4));
            inner.add(iconLabel);
            inner.add(Box.createVerticalStrut(12));
            inner.add(stateText);
            add(inner);
        }

        void showPlaceholder(String caption) {
            this.qrImage = null;
            iconLabel.setVisible(true);
            stateText.setVisible(true);
            stateText.setText(caption);
            repaint();
        }

        void showImage(BufferedImage image) {
            this.qrImage = image;
            iconLabel.setVisible(false);
            stateText.setVisible(false);
            repaint();
        }

        @Override
        protected void paintComponent(Graphics raw) {
            var g = (Graphics2D) raw.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                if (qrImage != null) {
                    g.setColor(Color.WHITE);
                    g.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 16, 16));
                    int pad = (getWidth() - qrImage.getWidth()) / 2;
                    g.drawImage(qrImage, pad, pad, null);
                } else {
                    g.setColor(DarkTheme.SURFACE);
                    g.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 16, 16));
                    g.setColor(DarkTheme.BORDER_SUBTLE);
                    g.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, getHeight() - 1f, 16, 16));
                }
            } finally {
                g.dispose();
            }
            super.paintComponent(raw);
        }
    }

    @Override
    public void close() {
        controller.close();
    }
}
