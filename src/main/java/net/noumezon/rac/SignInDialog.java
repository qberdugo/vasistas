package net.noumezon.rac;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.Arrays;
import java.util.prefs.Preferences;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

/**
 * Asks for the card user and password in a window. The password stays in a
 * char array; the user name is remembered for the card.
 */
final class SignInDialog {
    private static final String PREFERENCES = "net/noumezon/rac/app";
    private static final String USER_KEY = "user ";

    static final class Credentials {
        final String user;
        final char[] password;

        Credentials(String user, char[] password) {
            this.user = user;
            this.password = password;
        }

        void clear() {
            Arrays.fill(password, '\0');
        }
    }

    private SignInDialog() {}

    /** Returns null when the user cancels. Safe to call from any thread. */
    static Credentials ask(final Component parent, final Card card, final String user, final String purpose) {
        final Credentials[] result = new Credentials[1];
        Runnable show = new Runnable() {
            @Override
            public void run() {
                result[0] = show(parent, card, user, purpose);
            }
        };
        if (SwingUtilities.isEventDispatchThread()) {
            show.run();
        } else {
            try {
                SwingUtilities.invokeAndWait(show);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
        return result[0];
    }

    private static Credentials show(Component parent, Card card, String user, String purpose) {
        Preferences remembered = Preferences.userRoot().node(PREFERENCES);
        String userKey = USER_KEY + card.host;
        boolean remember = userKey.length() <= Preferences.MAX_KEY_LENGTH;
        if ((user == null || user.isEmpty()) && remember) {
            user = remembered.get(userKey, "");
        }
        JTextField userField = new JTextField(user == null ? "" : user, 18);
        JPasswordField passwordField = new JPasswordField(18);
        JPanel fields = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 0, 4, 8);
        c.anchor = GridBagConstraints.LINE_END;
        fields.add(new JLabel("User name"), c);
        c.gridy = 1;
        fields.add(new JLabel("Password"), c);
        c.gridx = 1;
        c.gridy = 0;
        c.anchor = GridBagConstraints.LINE_START;
        c.insets = new Insets(4, 0, 4, 0);
        fields.add(userField, c);
        c.gridy = 1;
        fields.add(passwordField, c);
        JPanel panel = new JPanel(new BorderLayout(0, 10));
        JLabel intro = new JLabel("<html><b>Sign in to the Remote Access Card at " + card + "</b><br>"
                + "<span style='font-size:smaller'>" + purpose + "</span></html>");
        intro.setBorder(BorderFactory.createEmptyBorder(0, 0, 4, 0));
        panel.add(intro, BorderLayout.NORTH);
        panel.add(fields, BorderLayout.CENTER);
        final JTextField focus = user == null || user.isEmpty() ? userField : passwordField;
        JOptionPane pane = new JOptionPane(panel, JOptionPane.PLAIN_MESSAGE, JOptionPane.OK_CANCEL_OPTION) {
            private static final long serialVersionUID = 1L;

            @Override
            public void selectInitialValue() {
                focus.requestFocusInWindow();
            }
        };
        javax.swing.JDialog dialog = pane.createDialog(parent, "Vasistas");
        AppIcon.showInDock(AppIcon.Badge.CONSOLE);
        Foreground.request();
        dialog.setVisible(true);
        dialog.dispose();
        Object choice = pane.getValue();
        if (!(choice instanceof Integer) || (Integer) choice != JOptionPane.OK_OPTION
                || userField.getText().trim().isEmpty()) {
            Arrays.fill(passwordField.getPassword(), '\0');
            passwordField.setText("");
            return null;
        }
        Credentials credentials = new Credentials(userField.getText().trim(), passwordField.getPassword());
        passwordField.setText("");
        if (remember) {
            remembered.put(userKey, credentials.user);
        }
        return credentials;
    }
}
