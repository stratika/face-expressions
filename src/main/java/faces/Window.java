package faces;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;

/** The wall of unseen faces on the left, how the learning goes on the right. */
final class Window extends JFrame {
    private static final Color PAPER = new Color(0x16181D), CARD = new Color(0x20242C), INK = new Color(0xF1F3F6), SOFT = new Color(0xA9B1BD),
            ORANGE = new Color(0xFF9800), BLUE = new Color(0x4FC3F7);
    private static final int COLUMNS = 8, ROWS = 5;

    private final List<Face> asked;
    private final Map<Face, Emotion> corrected = new HashMap<>();
    private final School school;
    private final JButton start = new JButton("Start training");
    private final JButton again = new JButton("Forget everything");
    private final JButton others = new JButton("Show other faces");
    private final JCheckBox slow = new JCheckBox("Slow down to watch");
    private final JLabel hint = new JLabel("Getting the GPU ready…");
    private final Wall wall = new Wall();
    private final Progress progress = new Progress();
    private School.News news;
    private int page;

    Window(List<Face> faces) {
        super("Face Expressions");
        asked = faces.stream().filter(Face::unseen).toList();
        school = new School(faces, n -> SwingUtilities.invokeLater(() -> show(n)), t -> SwingUtilities.invokeLater(() -> {
            t.printStackTrace();
            hint.setText("Stopped by an error: " + t.getMessage() + " (more in the terminal)");
        }));
        for (JButton b : new JButton[] { start, again, others }) {
            b.setEnabled(false);
        }
        start.addActionListener(e -> school.run(!news.running()));
        again.addActionListener(e -> {
            corrected.clear();
            school.restart();
        });
        others.addActionListener(e -> {
            page = (page + 1) % Math.ceilDiv(asked.size(), COLUMNS * ROWS);
            wall.repaint();
        });
        slow.addActionListener(e -> school.slow(slow.isSelected()));
        slow.setForeground(INK);
        slow.setOpaque(false);
        hint.setForeground(INK);
        hint.setFont(hint.getFont().deriveFont(15f));
        hint.setBorder(BorderFactory.createEmptyBorder(12, 16, 0, 16));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 8));
        buttons.setOpaque(false);
        for (JComponent c : new JComponent[] { start, again, others, slow }) {
            buttons.add(c);
        }
        JPanel top = new JPanel(new BorderLayout());
        top.setBackground(PAPER);
        top.add(hint, BorderLayout.NORTH);
        top.add(buttons, BorderLayout.CENTER);
        JLabel mode = new JLabel(Main.nativeImage() ? "native image mode" : "JVM mode");
        mode.setOpaque(true);
        mode.setBackground(Main.nativeImage() ? ORANGE : BLUE);
        mode.setForeground(PAPER);
        mode.setFont(mode.getFont().deriveFont(Font.BOLD, 13f));
        mode.setBorder(BorderFactory.createEmptyBorder(5, 12, 5, 12));
        JPanel corner = new JPanel(new FlowLayout(FlowLayout.RIGHT, 16, 8));
        corner.setOpaque(false);
        corner.add(mode);
        top.add(corner, BorderLayout.EAST);
        JPanel all = new JPanel(new BorderLayout());
        all.setBackground(PAPER);
        all.add(top, BorderLayout.NORTH);
        all.add(wall, BorderLayout.CENTER);
        all.add(progress, BorderLayout.EAST);
        setContentPane(all);
        setMinimumSize(new Dimension(1000, 640));
        setSize(1320, 800);
        setLocationRelativeTo(null);
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        school.open();
    }

    private void show(School.News n) {
        news = n;
        start.setText(n.running() ? "Pause" : n.done() ? "Finished" : n.exam().step() == 0 ? "Start training" : "Continue");
        start.setEnabled(n.running() || !n.done());
        again.setEnabled(true);
        others.setEnabled(true);
        hint.setText(n.exam().step() == 0 ? "The network knows nothing yet. Press Start training and watch it learn on your GPU."
                : n.running() ? "Learning now. It has never been shown the faces on this wall; the frames are its guesses."
                : n.done() ? "Lesson finished. Click a face to teach it the right answer: it learns at once."
                : "Paused. Press Continue, or click a face to teach it.");
        wall.repaint();
        progress.repaint();
    }

    private static Graphics2D smooth(Graphics g) {
        Graphics2D h = (Graphics2D) g.create();
        h.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        h.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        h.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        return h;
    }

    /** The faces the network is asked about, framed in the colour of its guess. */
    private final class Wall extends JComponent {
        Wall() {
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    int i = at(e.getX(), e.getY());
                    if (i >= 0 && news != null) {
                        menu(asked.get(i)).show(Wall.this, e.getX(), e.getY());
                    }
                }
            });
        }

        private int cell() {
            return Math.max(40, Math.min((getWidth() - 24) / COLUMNS, (getHeight() - 16) / ROWS - 22));
        }

        private int at(int x, int y) {
            int c = cell(), column = Math.floorDiv(x - 12, c), row = Math.floorDiv(y - 4, c + 22);
            int i = page * COLUMNS * ROWS + row * COLUMNS + column;
            return column < 0 || row < 0 || column >= COLUMNS || row >= ROWS || i >= asked.size() ? -1 : i;
        }

        private JPopupMenu menu(Face face) {
            JPopupMenu menu = new JPopupMenu();
            menu.add(new JLabel("  This face looks…"));
            for (Emotion e : Emotion.values()) {
                JMenuItem item = new JMenuItem(e.label + (e == face.experts() ? "  (the experts' answer)" : ""));
                item.addActionListener(a -> {
                    corrected.put(face, e);
                    school.correct(face, e);
                });
                menu.add(item);
            }
            return menu;
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = smooth(g0);
            int c = cell(), size = c - 12;
            g.setFont(getFont() == null ? new Font(Font.SANS_SERIF, Font.BOLD, 12) : getFont().deriveFont(Font.BOLD, Math.clamp(c / 9.5f, 7f, 13f)));
            for (int k = 0; k < COLUMNS * ROWS; k++) {
                int i = page * COLUMNS * ROWS + k;
                if (i >= asked.size()) {
                    break;
                }
                Face f = asked.get(i);
                int x = 12 + k % COLUMNS * c + 6, y = 4 + k / COLUMNS * (c + 22) + 6;
                boolean knows = news != null && news.exam().step() > 0;
                Emotion guess = knows ? news.exam().guess()[i] : null;
                Emotion truth = corrected.getOrDefault(f, f.experts());
                Color colour = knows ? guess.colour : new Color(0x5A6270);
                g.setColor(colour);
                g.fillRoundRect(x - 4, y - 4, size + 8, size + 26, 10, 10);
                g.drawImage(f.picture(), x, y, size, size, null);
                g.setColor(Color.WHITE);
                String text = knows ? (guess == truth ? "✓ " : "✗ ") + guess.label : "?";
                FontMetrics m = g.getFontMetrics();
                g.drawString(text, x + (size - m.stringWidth(text)) / 2, y + size + 16);
                if (corrected.containsKey(f)) {
                    String you = "you: " + truth.label;
                    g.setColor(new Color(0, 0, 0, 170));
                    g.fillRect(x, y, size, m.getHeight() + 2);
                    g.setColor(Color.WHITE);
                    g.drawString(you, x + 4, y + m.getAscent() + 1);
                }
            }
            g.dispose();
        }
    }

    /** The score, its curve, and the faces being learned at this moment. */
    private final class Progress extends JComponent {
        Progress() {
            setPreferredSize(new Dimension(380, 100));
        }

        private void text(Graphics2D g, String s, int x, int y, float size, int style, Color c) {
            g.setFont(new Font(Font.SANS_SERIF, style, 12).deriveFont(size));
            g.setColor(c);
            g.drawString(s, x, y);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = smooth(g0);
            int w = getWidth() - 16, h = getHeight() - 12;
            g.setColor(CARD);
            g.fillRoundRect(0, 0, w, h, 16, 16);
            if (news == null) {
                g.dispose();
                return;
            }
            Learner.Exam e = news.exam();
            int x = 18, right = w - 18, wide = right - x;
            text(g, e.step() == 0 ? "–" : Math.round(100 * e.score()) + "%", x, 58, 50, Font.BOLD, INK);
            text(g, "of " + e.counted() + " faces it has never", x + 130, 34, 13, Font.PLAIN, INK);
            text(g, "been shown are guessed right", x + 130, 52, 13, Font.PLAIN, INK);

            // the curve takes what the rest leaves over
            int top = 78, bottom = Math.max(top + 60, h - 372);
            g.setColor(new Color(0x343A45));
            for (int p = 0; p <= 100; p += 25) {
                int y = bottom - (bottom - top) * p / 100;
                g.drawLine(x + 34, y, right, y);
                text(g, p + "%", x, y + 4, 11, Font.PLAIN, SOFT);
                g.setColor(new Color(0x343A45));
            }
            text(g, "by chance", right - 56, bottom - (bottom - top) / 4 - 4, 11, Font.PLAIN, SOFT);
            int last = Math.max(Learner.LESSON, e.step());
            Path2D line = new Path2D.Double();
            for (Learner.Exam o : news.history()) {
                double px = x + 34 + (wide - 34.) * o.step() / last, py = bottom - (bottom - top) * o.score();
                if (line.getCurrentPoint() == null) {
                    line.moveTo(px, py);
                } else {
                    line.lineTo(px, py);
                }
            }
            g.setColor(new Color(0x4FC3F7));
            g.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(line);
            text(g, "training steps: " + e.step() + " of " + last, x + 34, bottom + 17, 11, Font.PLAIN, SOFT);

            int y = bottom + 44;
            for (Emotion o : Emotion.values()) {
                text(g, o.label, x, y, 12, Font.PLAIN, INK);
                g.setColor(new Color(0x343A45));
                g.fillRoundRect(x + 100, y - 10, wide - 145, 12, 6, 6);
                double share = e.step() == 0 ? 0 : e.share()[o.ordinal()];
                g.setColor(o.colour);
                g.fillRoundRect(x + 100, y - 10, (int) ((wide - 145) * share), 12, 6, 6);
                text(g, e.step() == 0 ? "–" : Math.round(100 * share) + "%", right - 36, y, 12, Font.BOLD, INK);
                y += 21;
            }

            y += 12;
            text(g, news.running() ? "Learning from these now" : "Learned from last", x, y, 12, Font.BOLD, INK);
            int s = (wide - 7 * 4) / 8;
            for (int i = 0; i < Math.min(16, news.batch().size()); i++) {
                g.drawImage(news.batch().get(i).picture(), x + i % 8 * (s + 4), y + 8 + i / 8 * (s + 4), s, s, null);
            }
            y += 8 + 2 * (s + 4) + 20;
            text(g, String.format("%.1f s of training · %.0f ms a step · %,d looks at a face", news.seconds(), news.millis(), e.step() * (long) Learner.BATCH), x, y, 12, Font.PLAIN, INK);
            text(g, String.format("%,d numbers in the network · %d taught by you", news.parameters(), news.corrections()), x, y + 18, 12, Font.PLAIN, INK);
            String on = "jitNN + TornadoVM on " + news.device();
            float fits = 12;
            while (fits > 8 && g.getFontMetrics(new Font(Font.SANS_SERIF, Font.PLAIN, 12).deriveFont(fits)).stringWidth(on) > wide) {
                fits -= .5f;
            }
            text(g, on, x, y + 36, fits, Font.PLAIN, INK);
            text(g, "It learns the expression a face shows, not what a person feels.", x, y + 62, 11, Font.PLAIN, SOFT);
            text(g, "Computer-made faces, nobody real: EmoNet-Face, CC BY 4.0.", x, y + 78, 11, Font.PLAIN, SOFT);
            g.dispose();
        }
    }
}
