package com.ncmbreaker.ui.account;

import com.ncmbreaker.DarkTheme;
import com.ncmbreaker.netease.auth.LoginSession;
import com.ncmbreaker.netease.auth.MembershipService;
import com.ncmbreaker.ui.UiIcons;
import com.ncmbreaker.ui.UiStyle;
import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.CancellationException;
import java.util.function.Consumer;

public final class AccountMenu extends JButton implements AutoCloseable {
    private final AccountPanel panel = new AccountPanel();
    private LoginSession session;
    private JDialog dialog;
    private JPopupMenu popup;
    private final UiStyle.PillLabel membershipBadge = new UiStyle.PillLabel("", DarkTheme.PRIMARY_HOVER, DarkTheme.SELECTION);
    private final JLabel expirationLabel = new JLabel();
    private final JMenuItem refreshMembership = new JMenuItem("刷新会员信息", UiIcons.refresh());
    private MembershipService.Info membership = MembershipService.Info.unknown();
    private SwingWorker<MembershipService.Info, Void> membershipWorker;
    private Consumer<LoginSession> sessionListener = value -> { };
    private boolean closed;

    public AccountMenu() {
        super("扫码登录");
        UiStyle.button(this);
        setIcon(UiIcons.user());
        setHorizontalTextPosition(SwingConstants.RIGHT);
        setIconTextGap(7);
        setMargin(new Insets(5, 12, 5, 12));
        setName("account.menu");
        setToolTipText("登录网易云账号");

        membershipBadge.setName("account.membership");
        expirationLabel.setForeground(DarkTheme.MUTED);
        expirationLabel.setFont(expirationLabel.getFont().deriveFont(12f));
        refreshMembership.setBorder(BorderFactory.createEmptyBorder(7, 12, 7, 12));
        refreshMembership.addActionListener(event -> loadMembership());
        panel.setSessionListener(this::sessionChanged);
        addActionListener(event -> showAccount());
    }

    public void setSessionListener(Consumer<LoginSession> listener) { sessionListener = listener; }
    public void restoreLogin() { panel.restoreLogin(); }

    private void sessionChanged(LoginSession value) {
        cancelMembership();
        if (popup != null) popup.setVisible(false);
        session = value;
        membership = MembershipService.Info.unknown();
        var account = value == null ? null : value.account();
        if (account == null) {
            setText("扫码登录");
            setIcon(UiIcons.user());
            setHorizontalTextPosition(SwingConstants.RIGHT);
        } else {
            setText(account.nickname());
            setIcon(UiIcons.chevronDown());
            setHorizontalTextPosition(SwingConstants.LEFT);
        }
        updateMembership();
        sessionListener.accept(value);
        if (account != null && dialog != null) dialog.setVisible(false);
        if (account != null) loadMembership();
    }

    private void loadMembership() {
        if (closed || session == null || membershipWorker != null) return;
        var current = session;
        var account = current.account();
        if (account == null) return;
        membershipWorker = new SwingWorker<>() {
            @Override protected MembershipService.Info doInBackground() throws Exception {
                return MembershipService.fetch(current.client(), account.userId());
            }
            @Override protected void done() {
                if (closed || session != current || membershipWorker != this) return;
                membershipWorker = null;
                try { membership = get(); }
                catch (CancellationException ignored) { membership = MembershipService.Info.unknown(); }
                catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    membership = MembershipService.Info.unknown();
                } catch (Exception exception) { membership = MembershipService.Info.unknown(); }
                updateMembership();
            }
        };
        updateMembership();
        membershipWorker.execute();
    }

    private void updateMembership() {
        boolean loading = membershipWorker != null;
        var label = loading ? "读取会员中…" : membership.label();
        membershipBadge.setText(label);
        boolean showExpiration = !loading && membership.expiresAt() != null;
        expirationLabel.setVisible(showExpiration);
        expirationLabel.setText(showExpiration ? "有效期至 " + DateTimeFormatter.ofPattern("yyyy-MM-dd")
                .withZone(ZoneId.systemDefault()).format(membership.expiresAt()) : "");
        refreshMembership.setEnabled(!loading && session != null && !closed);
        var account = session == null ? null : session.account();
        setToolTipText(account == null ? "登录网易云账号" : panel.hasSaveWarning()
                ? "登录状态未保存，下次启动需要重新扫码" : account.nickname() + "（UID：" + account.userId() + "）· " + label);
        if (popup != null && popup.isVisible()) popup.pack();
    }

    private void cancelMembership() {
        if (membershipWorker != null) membershipWorker.cancel(true);
        membershipWorker = null;
    }

    private void showMenu() {
        popup = new JPopupMenu();
        var account = session.account();
        var identity = new JPanel();
        identity.setLayout(new BoxLayout(identity, BoxLayout.Y_AXIS));
        identity.setOpaque(false);
        identity.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));

        var name = new JLabel(account.nickname());
        name.setFont(name.getFont().deriveFont(Font.BOLD, 14f));
        name.putClientProperty("html.disable", Boolean.TRUE);
        name.setAlignmentX(Component.LEFT_ALIGNMENT);
        identity.add(name);

        var id = new JLabel("UID：" + account.userId());
        id.setForeground(DarkTheme.MUTED);
        id.setFont(id.getFont().deriveFont(12f));
        id.setAlignmentX(Component.LEFT_ALIGNMENT);
        id.setBorder(BorderFactory.createEmptyBorder(3, 0, 6, 0));
        identity.add(id);

        var badgeRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        badgeRow.setOpaque(false);
        badgeRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        badgeRow.add(membershipBadge);
        identity.add(badgeRow);

        if (expirationLabel.isVisible()) {
            expirationLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
            expirationLabel.setBorder(BorderFactory.createEmptyBorder(5, 0, 0, 0));
            identity.add(expirationLabel);
        }
        if (panel.hasSaveWarning()) {
            var warning = new JLabel("登录状态未保存，下次启动需要重新扫码");
            warning.setForeground(DarkTheme.WARNING);
            warning.setFont(warning.getFont().deriveFont(12f));
            warning.setAlignmentX(Component.LEFT_ALIGNMENT);
            warning.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
            identity.add(warning);
        }
        popup.add(identity);
        popup.addSeparator();
        popup.add(refreshMembership);
        var logout = new JMenuItem("退出登录");
        logout.setForeground(DarkTheme.DANGER);
        logout.setBorder(BorderFactory.createEmptyBorder(7, 12, 7, 12));
        logout.addActionListener(event -> panel.logout());
        popup.add(logout);
        popup.show(this, getWidth() - popup.getPreferredSize().width, getHeight() + 6);
    }

    public void showAccount() {
        if (closed) return;
        if (session != null) {
            showMenu();
            return;
        }
        if (dialog == null) {
            dialog = new JDialog(SwingUtilities.getWindowAncestor(this), "扫码登录网易云账号", Dialog.ModalityType.MODELESS);
            dialog.setDefaultCloseOperation(WindowConstants.HIDE_ON_CLOSE);
            dialog.setContentPane(panel);
            dialog.setResizable(false);
            dialog.getRootPane().registerKeyboardAction(event -> hideAccount(),
                    KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
            dialog.addWindowListener(new WindowAdapter() {
                @Override public void windowClosing(WindowEvent event) { panel.deactivate(); }
            });
        }
        panel.activate();
        dialog.pack();
        dialog.setLocationRelativeTo(SwingUtilities.getWindowAncestor(this));
        dialog.setVisible(true);
        dialog.toFront();
    }

    private void hideAccount() {
        panel.deactivate();
        dialog.setVisible(false);
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        cancelMembership();
        if (popup != null) popup.setVisible(false);
        panel.close();
        if (dialog != null) dialog.dispose();
    }
}
