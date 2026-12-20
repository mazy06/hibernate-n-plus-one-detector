package nplusone;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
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

    private static void show() {
        JFrame window=new JFrame(TITLE);
        JPanel panel=new JPanel(new BorderLayout(0,14));
        panel.setBorder(new EmptyBorder(20,24,20,24));
        JPanel header=new JPanel(new GridLayout(0,1,0,4));
        JLabel title=new JLabel(TITLE);
        title.setFont(title.getFont().deriveFont(Font.BOLD,23f));
        header.add(title);
        header.add(new JLabel("Collez des requêtes SELECT ou ouvrez un journal Hibernate. Une requête par ligne."));
        header.add(new JLabel("Lecture locale uniquement. Aucune requête ne sera exécutée."));
        panel.add(header,BorderLayout.NORTH);
        JTextArea input=new JTextArea(SAMPLE,9,65), output=new JTextArea(9,65);
        for (var field : new JTextArea[]{input,output}) {
            field.setFont(new Font(Font.MONOSPACED,Font.PLAIN,13));
            field.setBorder(new EmptyBorder(12,12,12,12));
        }
        output.setEditable(false);output.setLineWrap(true);output.setWrapStyleWord(true);
        JSplitPane split=new JSplitPane(JSplitPane.VERTICAL_SPLIT,new JScrollPane(input),new JScrollPane(output));
        split.setResizeWeight(.5);panel.add(split,BorderLayout.CENTER);
        JPanel footer=new JPanel(new BorderLayout(0,8));
        JPanel buttons=new JPanel(new FlowLayout(FlowLayout.LEFT,6,0));
        JSpinner threshold=new JSpinner(new SpinnerNumberModel(3,2,100000,1));
        JButton load=new JButton("Ouvrir un journal…"),example=new JButton("Exemple"),run=new JButton("Analyser");
        buttons.add(load);buttons.add(example);buttons.add(new JLabel("   Seuil de répétition"));buttons.add(threshold);buttons.add(run);
        footer.add(buttons,BorderLayout.NORTH);
        footer.add(new JLabel("<html>Les requêtes sont comparées à l’identique. Un doublon ne prouve pas une anomalie N+1.<br>Pour retrouver la ligne Java en cause, utilisez la bibliothèque du projet dans vos tests JUnit.</html>"),BorderLayout.SOUTH);
        panel.add(footer,BorderLayout.SOUTH);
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
        window.setContentPane(panel);window.getRootPane().setDefaultButton(run);
        window.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        window.pack();window.setMinimumSize(new Dimension(690,490));window.setLocationRelativeTo(null);
        window.setVisible(true);run.doClick();
    }
    public static void main(String[] args) throws Exception {
        if(args.length==1 && "--self-test".equals(args[0])){
            if(!analyze(SAMPLE,3).contains("3 exécutions") || analyze(SAMPLE,4).contains("3 exécutions")
                || !analyze("update x set y=1",3).startsWith("Aucune"))throw new AssertionError();
            System.out.println("Détection des répétitions vérifiée."); return;
        }
        UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        SwingUtilities.invokeLater(DesktopApp::show);
    }
}
