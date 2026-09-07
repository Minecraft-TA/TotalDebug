package com.github.minecraft_ta.totalDebugCompanion.ui.components.editors;

import com.github.minecraft_ta.totalDebugCompanion.CompanionApp;
import com.github.minecraft_ta.totalDebugCompanion.behavior.BehaviorController;
import com.github.minecraft_ta.totalDebugCompanion.behavior.BehaviorCompilation;
import com.github.minecraft_ta.totalDebugCompanion.behavior.BehaviorDocument;
import com.github.minecraft_ta.totalDebugCompanion.behavior.BehaviorTransport;
import com.github.minecraft_ta.totalDebugCompanion.jdt.diagnostics.CustomJavaParser;
import com.github.minecraft_ta.totalDebugCompanion.jdt.completion.CompletionItem;
import com.github.minecraft_ta.totalDebugCompanion.jdt.completion.CustomCompletionRequestor;
import com.github.minecraft_ta.totalDebugCompanion.jdt.completion.SnippetCompletionAdapter;
import com.github.minecraft_ta.totalDebugCompanion.jdt.impls.CompilationUnitImpl;
import com.github.minecraft_ta.totalDebugCompanion.model.BehaviorView;
import com.github.minecraft_ta.totalDebugCompanion.ui.views.CodeCompletionPopup;
import com.github.minecraft_ta.totalDebugCompanion.ui.views.MainWindow;
import com.github.minecraft_ta.totalDebugCompanion.util.DocumentChangeListener;
import com.github.minecraft_ta.totalDebugCompanion.util.UIUtils;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorDefinition.Kind;

import javax.swing.*;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.event.ActionEvent;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.CompletableFuture;

/** Full Java editor for a saved behavior definition. Only Apply publishes executable code. */
public final class BehaviorPanel extends AbstractCodeViewPanel {
    private final BehaviorView view;
    private final BehaviorTransport transport = new BehaviorTransport();
    private final ExecutorService saves = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "Behavior source saves");
        thread.setDaemon(true);
        return thread;
    });
    private final BehaviorController controller;
    private final JButton apply = new JButton("Apply");
    private final JButton bindHeld = new JButton("Bind held");
    private final JButton bindBlock = new JButton("Bind targeted block");
    private final JTextArea status = new JTextArea(3, 60);
    private final Timer saveTimer;
    private final SnippetCompletionAdapter snippets = new SnippetCompletionAdapter(this.editorPane);
    private CodeCompletionPopup completionPopup;
    private CustomCompletionRequestor completionRequest;
    private boolean disposed;
    private boolean waitingToClose;

    public BehaviorPanel(BehaviorView view) {
        super(view.getPath().toString(), view.getDocument().entryClass());
        this.view = view;
        this.controller = new BehaviorController(view.getPath(), view.getDocument(),
                new BehaviorCompilation(CompanionApp::compileJava, CompanionApp::isCurrentRuntimeInventory),
                this.transport, this.saves, SwingUtilities::invokeLater, this::showStatus);
        var header = new JPanel(new FlowLayout(FlowLayout.LEFT));
        header.add(this.apply);
        header.add(this.bindHeld);
        if (view.getDocument().kind() == Kind.BLOCK) header.add(this.bindBlock);
        var identity = new JLabel(view.getDocument().kind() + " · " + view.getDocument().id());
        identity.setToolTipText("This saved identity links objects to the same applied behavior.");
        header.add(identity);
        setHeaderComponent(header);
        this.apply.setToolTipText("Compile and install this source for every object linked to this behavior.");
        this.bindHeld.setToolTipText("Link the held debug item or debug block item to the last applied definition.");
        this.bindBlock.setToolTipText("Link the debug block under the crosshair to the last applied definition.");
        this.apply.addActionListener(event -> this.controller.apply(snapshot()));
        this.bindHeld.addActionListener(event -> this.controller.bind(snapshot(), false));
        this.bindBlock.addActionListener(event -> this.controller.bind(snapshot(), true));

        this.status.setEditable(false);
        this.status.setLineWrap(true);
        this.status.setWrapStyleWord(true);
        this.status.setText("Source autosaves. Apply installs changes. Bind links an object to the last applied version.");
        add(new JScrollPane(this.status), BorderLayout.SOUTH);
        this.editorPane.addParser(new CustomJavaParser(view.getPath().toString()));
        this.editorPane.setText(view.getDocument().source());
        this.saveTimer = new Timer(500, event -> saveSource());
        this.saveTimer.setRepeats(false);
        this.editorPane.getDocument().addDocumentListener((DocumentChangeListener) event -> this.saveTimer.restart());
        this.editorPane.getInputMap().put(KeyStroke.getKeyStroke("control S"), "saveBehaviorSource");
        this.editorPane.getActionMap().put("saveBehaviorSource", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) { saveSource(); }
        });
        this.editorPane.getInputMap().put(KeyStroke.getKeyStroke("control SPACE"), "completeBehavior");
        this.editorPane.getActionMap().put("completeBehavior", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) { requestCompletion(); }
        });
        this.editorPane.addCaretListener(event -> cancelCompletion());
    }

    private void requestCompletion() {
        cancelCompletion();
        var unit = new CompilationUnitImpl(this.view.getDocument().entryClass(), UIUtils.getText(this.editorPane));
        int offset = this.editorPane.getCaretPosition();
        var request = new CustomCompletionRequestor(unit, offset, (completed, items) -> SwingUtilities.invokeLater(() -> {
            if (this.disposed || completed != this.completionRequest || completed.isCanceled()
                    || !this.editorPane.isFocusOwner() || items.isEmpty()) return;
            if (this.completionPopup == null) this.completionPopup = new CodeCompletionPopup(MainWindow.INSTANCE);
            this.completionPopup.setKeyEnterListener(this::insertCompletion);
            this.completionPopup.setItems(items);
            this.completionPopup.show(this.editorPane);
        }));
        this.completionRequest = request;
        CompletableFuture.runAsync(() -> {
            try {
                unit.codeComplete(offset, request, request);
            } catch (Exception exception) {
                if (!request.isCanceled()) SwingUtilities.invokeLater(() -> {
                    if (!this.disposed) this.bottomInformationBar.setFailureInfoText("Completion failed: " + exception.getMessage());
                });
            }
        });
    }

    private void insertCompletion(CompletionItem item) {
        if (item.getRequestor() != this.completionRequest || item.getRequestor().isCanceled()) return;
        this.editorPane.beginAtomicEdit();
        try {
            var snippetEdits = item.getTextEdits().stream().filter(edit -> edit.isSnippet())
                    .toArray(com.github.minecraft_ta.totalDebugCompanion.jdt.completion.CustomTextEdit[]::new);
            if (snippetEdits.length != 0) this.snippets.insert(snippetEdits);
            for (var edit : item.getTextEdits()) {
                if (edit.isSnippet()) continue;
                this.snippets.beginIgnoredDocumentChange();
                try {
                    ((org.fife.ui.rsyntaxtextarea.RSyntaxDocument) this.editorPane.getDocument()).replace(
                            edit.getRange().getOffset(), edit.getRange().getLength(), edit.getNewText(), null);
                } finally {
                    this.snippets.endIgnoredDocumentChange();
                }
            }
        } catch (javax.swing.text.BadLocationException exception) {
            this.bottomInformationBar.setFailureInfoText("Unable to insert completion: " + exception.getMessage());
        } finally {
            this.editorPane.endAtomicEdit();
            cancelCompletion();
        }
    }

    private void cancelCompletion() {
        if (this.completionRequest != null) this.completionRequest.setCanceled(true);
        if (this.completionPopup != null) this.completionPopup.setVisible(false);
    }

    private BehaviorDocument snapshot() {
        if (!SwingUtilities.isEventDispatchThread()) throw new IllegalStateException("Capture behavior source on the EDT");
        return this.view.getDocument().withSource(UIUtils.getText(this.editorPane));
    }

    private void saveSource() {
        this.saveTimer.stop();
        BehaviorDocument document = snapshot();
        if (this.controller.isSaved(document)) return;
        this.controller.save(document).whenCompleteAsync((ignored, failure) -> {
            if (this.disposed) return;
            if (failure != null) {
                Throwable cause = failure.getCause() == null ? failure : failure.getCause();
                this.status.setText("Unable to save behavior source: " + cause.getMessage());
                this.bottomInformationBar.setFailureInfoText("Behavior source save failed");
            } else if (this.waitingToClose) {
                this.waitingToClose = false;
                this.bottomInformationBar.setSuccessInfoText("Source saved. The editor can now close.");
            }
        }, SwingUtilities::invokeLater);
    }

    private void showStatus(BehaviorController.Status value) {
        if (this.disposed) return;
        this.apply.setEnabled(!value.busy());
        this.bindHeld.setEnabled(!value.busy());
        this.bindBlock.setEnabled(!value.busy());
        this.status.setText(value.message());
        this.status.setCaretPosition(0);
        if (value.failure()) this.bottomInformationBar.setFailureInfoText(value.message());
        else if (value.busy()) this.bottomInformationBar.setProcessInfoText(value.message());
        else this.bottomInformationBar.setSuccessInfoText(value.message());
    }

    public boolean canClose() {
        if (this.controller.isSaved(snapshot())) return true;
        this.waitingToClose = true;
        saveSource();
        this.bottomInformationBar.setProcessInfoText("Saving source. Close the editor again after saving finishes.");
        return false;
    }

    @Override public void dispose() {
        this.disposed = true;
        this.saveTimer.stop();
        this.transport.close();
        cancelCompletion();
        if (this.completionPopup != null) this.completionPopup.dispose();
        this.saves.shutdown();
        super.dispose();
    }
}
