package br.arara.app;

import br.arara.core.Snippet;
import br.arara.core.SnippetStore;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.KeyboardFocusManager;
import java.awt.event.KeyEvent;
import java.util.List;
import java.util.Set;

/** Frases-atalho: "quando eu falar só X, cole este texto". */
final class SnippetsPage extends MainView.Page {
    private final SnippetStore snippets;
    private final Runnable onChange;
    private final JTextField phrase = Ui.field("ex.: prompt revisão");
    private final JTextArea text = new JTextArea(3, 20);
    private final JScrollPane textScroll;
    private final JButton add = Ui.button("Adicionar", "plus", Ui.Kind.PRIMARY);
    private final JButton cancel = Ui.link("Cancelar", Theme.semibold(13), Theme.TEXT_SOFT);
    private final JLabel message = Ui.label("", Theme.semibold(13), Theme.AMBER_TEXT);
    private final JLabel count = Ui.label("", Theme.semibold(12), Theme.TEXT_SOFT);
    private final JPanel rows = Ui.column();
    /** A frase que está sendo editada; null quando o formulário é de uma nova. */
    private Snippet editing;

    SnippetsPage(SnippetStore snippets, Runnable onChange) {
        this.snippets = snippets;
        this.onChange = onChange;
        phrase.getAccessibleContext().setAccessibleName("Quando eu falar");
        text.getAccessibleContext().setAccessibleName("Colar este texto");
        text.putClientProperty(com.formdev.flatlaf.FlatClientProperties.PLACEHOLDER_TEXT,
                "ex.: Revise este código procurando bugs, problemas de segurança e pontos de melhoria.");
        text.setFont(Theme.regular(14));
        text.setMargin(new Insets(9, 16, 9, 16));
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        // Tab sai do campo (em vez de virar um caractere), como nos outros campos.
        text.setFocusTraversalKeys(KeyboardFocusManager.FORWARD_TRAVERSAL_KEYS,
                Set.of(KeyStroke.getKeyStroke(KeyEvent.VK_TAB, 0)));
        text.setFocusTraversalKeys(KeyboardFocusManager.BACKWARD_TRAVERSAL_KEYS,
                Set.of(KeyStroke.getKeyStroke(KeyEvent.VK_TAB, KeyEvent.SHIFT_DOWN_MASK)));
        textScroll = new JScrollPane(text);
        textScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        textScroll.putClientProperty(com.formdev.flatlaf.FlatClientProperties.STYLE, "arc:20");
        textScroll.setPreferredSize(new Dimension(250, 110));
        add.addActionListener(e -> save());
        phrase.addActionListener(e -> save());
        cancel.addActionListener(e -> reset());
        cancel.setVisible(false);

        Ui.Round form = Ui.card(new GridBagLayout());
        form.setBorder(new EmptyBorder(16, 20, 18, 30));
        GridBagConstraints c = new GridBagConstraints();
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(0, 0, 8, 0);
        form.add(Ui.caption("QUANDO EU FALAR"), c);
        c.gridx = 2;
        form.add(Ui.caption("COLAR ESTE TEXTO"), c);
        c.gridy = 1;
        c.insets = new Insets(0, 0, 0, 0);
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        c.gridx = 0;
        c.anchor = GridBagConstraints.NORTHWEST;
        form.add(phrase, c);
        c.gridx = 2;
        form.add(textScroll, c);
        c.weightx = 0;
        c.gridx = 1;
        c.insets = new Insets(10, 0, 0, 0);
        form.add(new JLabel(Ui.icon("arrow-right", 20, Theme.TEXT_SOFT)), c);
        c.gridx = 3;
        c.fill = GridBagConstraints.NONE;
        c.insets = new Insets(0, 74, 0, 0);
        JPanel buttons = Ui.column(add, Ui.gap(6), cancel);
        form.add(buttons, c);
        c.gridx = 0;
        c.gridy = 2;
        c.gridwidth = 3;
        c.insets = new Insets(10, 0, 0, 0);
        form.add(message, c);
        message.setVisible(false);
        phrase.setPreferredSize(new Dimension(250, 40));

        Ui.Round table = Ui.card(new BorderLayout());
        table.setBorder(new EmptyBorder(16, 16, 12, 16));
        table.add(line(Ui.caption("QUANDO EU FALAR"), Ui.caption("COLAR ESTE TEXTO"), count, false), BorderLayout.NORTH);
        table.add(Ui.scroll(rows));

        JPanel content = new JPanel(new BorderLayout(0, 20));
        content.setOpaque(false);
        content.add(form, BorderLayout.NORTH);
        content.add(table);
        add(content);
    }

    @Override
    String title() {
        return "Frases-atalho";
    }

    @Override
    String subtitle() {
        return "Fale uma frase curta e o Arara cola um texto inteiro no lugar.";
    }

    @Override
    void refresh() {
        List<Snippet> all = snippets.all();
        count.setText(all.size() + (all.size() == 1 ? " frase" : " frases"));
        rows.removeAll();
        for (Snippet s : all) {
            JButton edit = Ui.iconButton("pencil", "Editar " + s.frase());
            edit.addActionListener(e -> edit(s));
            JButton remove = Ui.iconButton("trash-2", "Remover " + s.frase());
            remove.addActionListener(e -> {
                snippets.remove(s);
                if (s.equals(editing)) reset();
                onChange.run();
            });
            JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
            actions.setOpaque(false);
            actions.add(edit);
            actions.add(remove);
            JLabel preview = Ui.label(s.texto().replaceAll("\\s*\\R\\s*", "  "), Theme.regular(14), Theme.TEXT_SOFT);
            rows.add(line(Ui.label(s.frase(), Theme.bold(16), Theme.TEXT), preview, actions, true));
        }
        if (all.isEmpty()) {
            JLabel none = Ui.label("Nenhuma frase ainda. Cadastre a primeira aqui em cima.", Theme.regular(14), Theme.TEXT_SOFT);
            none.setBorder(new EmptyBorder(24, 8, 24, 8));
            rows.add(none);
        }
        rows.revalidate();
        rows.repaint();
    }

    String phraseText() {
        return phrase.getText();
    }

    String textText() {
        return text.getText();
    }

    String messageText() {
        return message.isVisible() ? message.getText() : "";
    }

    void fill(String phraseValue, String textValue) {
        phrase.setText(phraseValue);
        text.setText(textValue);
    }

    /** Adiciona (ou, em edição, salva) o que está no formulário; se não der, explica com jeito. */
    void save() {
        try {
            if (editing == null) snippets.add(new Snippet(phrase.getText(), text.getText()));
            else snippets.replace(editing, new Snippet(phrase.getText(), text.getText()));
        } catch (IllegalArgumentException e) {
            message.setText(e.getMessage());
            message.setVisible(true);
            (phrase.getText().isBlank() || e.getMessage().startsWith("Já") ? phrase : text).requestFocusInWindow();
            return;
        }
        reset();
        phrase.requestFocusInWindow();
        onChange.run();
    }

    private void edit(Snippet s) {
        editing = s;
        phrase.setText(s.frase());
        text.setText(s.texto());
        text.setCaretPosition(0);
        message.setVisible(false);
        add.setText("Salvar");
        cancel.setVisible(true);
        phrase.requestFocusInWindow();
    }

    private void reset() {
        editing = null;
        phrase.setText("");
        text.setText("");
        message.setVisible(false);
        add.setText("Adicionar");
        cancel.setVisible(false);
    }

    /** Linha da tabela: duas metades iguais e uma coluna fixa à direita; frases levam a seta e a divisória. */
    private static JPanel line(javax.swing.JComponent left, javax.swing.JComponent right, javax.swing.JComponent end,
            boolean entry) {
        JPanel leftHalf = new JPanel(new BorderLayout());
        leftHalf.setOpaque(false);
        leftHalf.add(left);
        if (entry) {
            JLabel arrow = new JLabel(Ui.icon("arrow-right", 20, Theme.BORDER));
            arrow.setBorder(new EmptyBorder(0, 0, 0, 28));
            leftHalf.add(arrow, BorderLayout.EAST);
        }
        JPanel halves = new JPanel(new GridLayout(1, 2));
        halves.setOpaque(false);
        halves.add(leftHalf);
        halves.add(right);
        JPanel endBox = Ui.centerY(end);
        endBox.setPreferredSize(new Dimension(90, 0));
        JPanel row = new JPanel(new BorderLayout());
        row.setOpaque(false);
        row.add(halves);
        row.add(endBox, BorderLayout.EAST);
        row.setBorder(entry ? new CompoundBorder(new MatteBorder(1, 0, 0, 0, Theme.BORDER),
                new EmptyBorder(14, 8, 14, 8)) : new EmptyBorder(4, 8, 14, 8));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, entry ? 70 : 40));
        return row;
    }
}
