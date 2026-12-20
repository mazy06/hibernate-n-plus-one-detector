package nplusone;

import javax.swing.*;
import java.awt.*;
import java.nio.file.*;
import java.util.regex.*;

public final class DesktopApp {
    private static final String TITLE="Hibernate N+1 Detector";
    private static final String SAMPLE="""
        Hibernate: select id, name from author
        Hibernate: select title from book where author_id=?
        Hibernate: select title from book where author_id=?
        Hibernate: select title from book where author_id=?
        """;
    private static final Pattern SQL = Pattern.compile("(?i)^(?:.*?(?:Hibernate:|org\\.hibernate\\.SQL\\s*(?:[:\\-]+)?)\\s*)?(select\\s+.+)$");
    private static final int LIMIT = 5 * 1024 * 1024;

    private static String analyze(String input, int threshold) {
        try (NPlusOne.Recording recording = NPlusOne.start(false)) {
            input.lines().map(String::strip).forEach(line -> {
                Matcher match = SQL.matcher(line);
                if (match.matches()) NPlusOne.record(match.group(1).replaceAll(";+$","").strip());
            });
            var problems = recording.problems(threshold);
            if (recording.count()==0) return "Aucune requête SELECT reconnue. Collez une requête complète par ligne.";
            StringBuilder result = new StringBuilder("Requêtes SELECT lues : ").append(recording.count())
                    .append("\nRequêtes répétées au moins ").append(threshold).append(" fois : ").append(problems.size());
            for (var problem : problems)
                result.append("\n\n").append(problem.count()).append(" exécutions\n").append(problem.sql());
            if (!problems.isEmpty())
                result.append("\n\nVérifiez si ces appels proviennent d’une boucle. Une jointure, un chargement par lot ou une clause IN peuvent les regrouper.");
            return result.toString();
        }
    }

    private final org.fife.ui.rsyntaxtextarea.RSyntaxTextArea input = createEditor();

    private static org.fife.ui.rsyntaxtextarea.RSyntaxTextArea createEditor() {
        if (!GraphicsEnvironment.isHeadless()) return new org.fife.ui.rsyntaxtextarea.RSyntaxTextArea();
        // RSyntaxTextArea queries window graphics for font metrics when printing offscreen.
        return new org.fife.ui.rsyntaxtextarea.RSyntaxTextArea() {
            @Override public Graphics getGraphics() {
                return new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_RGB).createGraphics();
            }
        };
    }
    private final org.fife.ui.rtextarea.RTextScrollPane journal = new org.fife.ui.rtextarea.RTextScrollPane(input, true);
    private final JTextArea output = new JTextArea();
    private final JButton run = new JButton("Analyser");
    private JFrame window;

    private void restyle() {
        Look.editor(input, journal);
        Look.console(output);
    }

    private JPanel content() {
        Look.primary(run, true);
        JButton load = new JButton("Ouvrir un journal…", Look.Glyph.FOLDER);
        JButton example = new JButton("Exemple");
        JPanel header = Look.header(TITLE, null, this::restyle, load, example);
        input.setSyntaxEditingStyle(org.fife.ui.rsyntaxtextarea.SyntaxConstants.SYNTAX_STYLE_SQL);
        input.setHighlightCurrentLine(false);
        input.setText(SAMPLE);
        input.setCaretPosition(0);
        input.getAccessibleContext().setAccessibleName("Journal Hibernate");
        output.getAccessibleContext().setAccessibleName("Résultats de l’analyse");
        journal.setBorder(BorderFactory.createEmptyBorder());
        restyle();

        JSpinner threshold = new JSpinner(new SpinnerNumberModel(3, 2, 100000, 1));
        threshold.setPreferredSize(new Dimension(96, 34));
        JLabel caption = new JLabel("Seuil de répétition");
        caption.setLabelFor(threshold);
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT,
                Look.pane(Look.label("Journal Hibernate", "muted", Font.BOLD, 12), journal),
                Look.pane(Look.label("Résultats de l’analyse", "muted", Font.BOLD, 12), Look.scroll(output), Look.copy(output)));
        split.setContinuousLayout(true);
        split.setBorder(null);
        split.setResizeWeight(.5);
        split.setDividerLocation(230);
        split.getTopComponent().setMinimumSize(new Dimension(220, 100));
        split.getBottomComponent().setMinimumSize(new Dimension(220, 100));
        load.addActionListener(e->{
            JFileChooser file=new JFileChooser();
            if(file.showOpenDialog(window)!=JFileChooser.APPROVE_OPTION)return;
            try {
                Path p=file.getSelectedFile().toPath();
                if(!Files.isRegularFile(p)||Files.size(p)>LIMIT)throw new IllegalArgumentException("Choisissez un fichier texte de 5 Mo maximum.");
                input.setText(Files.readString(p));input.setCaretPosition(0);output.setText("Journal prêt à analyser.");
            } catch(Exception ex){JOptionPane.showMessageDialog(window,ex.getMessage());}
        });
        example.addActionListener(e->{input.setText(SAMPLE);threshold.setValue(3);run.doClick();});
        run.addActionListener(e->{
            try{threshold.commitEdit();}catch(java.text.ParseException ex){output.setText("Le seuil doit être un nombre entier à partir de 2.");return;}
            if(input.getDocument().getLength()>LIMIT){output.setText("Limitez le texte à 5 Mo.");return;}
            String source=input.getText();int limit=(Integer)threshold.getValue();
            run.setEnabled(false);load.setEnabled(false);example.setEnabled(false);input.setEditable(false);
            output.setText("Analyse en cours…");
            new SwingWorker<String,Void>(){
                protected String doInBackground(){return analyze(source,limit);}
                protected void done(){
                    try{output.setText(get());output.setCaretPosition(0);}
                    catch(Exception ex){output.setText("Échec de l’analyse. Vérifiez le format du journal.");}
                    run.setEnabled(true);load.setEnabled(true);example.setEnabled(true);input.setEditable(true);
                }
            }.execute();
        });
        return Look.layout(header, "Une requête SELECT par ligne. Le journal est lu sans exécuter le SQL.",
                Look.row(caption, threshold, run), split,
                Look.label("Un doublon ne prouve pas un problème N+1. Utilisez la bibliothèque JUnit pour retrouver la ligne Java.", "muted", Font.PLAIN, 12));
    }

    private void show() {
        window = new JFrame(TITLE);
        Look.show(window, content(), run);
        run.doClick();
    }

    public static void main(String[] args) throws Exception {
        if(args.length==1 && "--self-test".equals(args[0])){
            if(!analyze(SAMPLE,3).contains("3 exécutions") || analyze(SAMPLE,4).contains("3 exécutions")
                || !analyze("update x set y=1",3).startsWith("Aucune"))throw new AssertionError();
            System.out.println("Détection des répétitions vérifiée."); return;
        }
        if (args.length == 1 && "--check-ui".equals(args[0])) {
            Look.check(root -> {
                DesktopApp app = new DesktopApp();
                JPanel panel = app.content();
                app.output.setText(analyze(SAMPLE, 3));
                root.setDefaultButton(app.run);
                return panel;
            });
            return;
        }
        System.setProperty("apple.awt.application.name", TITLE);
        SwingUtilities.invokeLater(() -> {
            Look.install();
            new DesktopApp().show();
        });
    }
}
