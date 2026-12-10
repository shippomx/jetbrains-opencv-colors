package opencv.colors;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.editor.EditorCustomElementRenderer;
import com.intellij.openapi.editor.EditorKind;
import com.intellij.openapi.editor.Inlay;
import com.intellij.openapi.editor.event.DocumentEvent;
import com.intellij.openapi.editor.event.DocumentListener;
import com.intellij.openapi.editor.event.EditorFactoryEvent;
import com.intellij.openapi.editor.event.EditorFactoryListener;
import com.intellij.openapi.editor.event.EditorMouseEvent;
import com.intellij.openapi.editor.event.EditorMouseListener;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.util.Key;
import com.intellij.ui.ColorChooserService;
import com.intellij.ui.ColorPickerListener;
import com.intellij.util.Alarm;
import com.intellij.util.ui.ColorIcon;
import com.intellij.util.ui.JBUI;

import java.awt.Color;
import java.awt.Graphics;
import java.awt.Rectangle;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.swing.SwingUtilities;

public final class ColorEditorListener implements EditorFactoryListener {
    private static final Set<String> EXTENSIONS =
            Set.of("c", "cc", "cpp", "cxx", "c++", "h", "hh", "hpp", "hxx", "h++", "ipp", "inl", "tpp", "ixx", "cppm", "m", "mm", "cu", "cuh");
    private static final Key<Alarm> REFRESH = Key.create("opencv.colors.refresh");

    @Override
    public void editorCreated(EditorFactoryEvent event) {
        Editor editor = event.getEditor();
        Document document = editor.getDocument();
        var file = FileDocumentManager.getInstance().getFile(document);
        if (editor.getProject() == null || editor.getEditorKind() != EditorKind.MAIN_EDITOR
                || file == null || file.getExtension() == null
                || !EXTENSIONS.contains(file.getExtension().toLowerCase(Locale.ROOT))) return;

        Alarm refresh = new Alarm(Alarm.ThreadToUse.SWING_THREAD);
        editor.putUserData(REFRESH, refresh);
        document.addDocumentListener(new DocumentListener() {
            @Override
            public void documentChanged(DocumentEvent event) {
                refresh.cancelAllRequests();
                refresh.addRequest(() -> render(editor), 180);
            }
        }, refresh);
        editor.addEditorMouseListener(new EditorMouseListener() {
            @Override
            public void mouseClicked(EditorMouseEvent event) {
                if (!SwingUtilities.isLeftMouseButton(event.getMouseEvent())) return;
                var inlay = editor.getInlayModel().getElementAt(event.getMouseEvent().getPoint(), Swatch.class);
                if (inlay == null) return;
                event.consume();
                Swatch swatch = inlay.getRenderer();
                ApplicationManager.getApplication().invokeLater(() -> choose(editor, swatch));
            }
        }, refresh);
        refresh.addRequest(() -> render(editor), 0);
    }

    @Override
    public void editorReleased(EditorFactoryEvent event) {
        Alarm refresh = event.getEditor().getUserData(REFRESH);
        if (refresh != null) Disposer.dispose(refresh);
    }

    private static void render(Editor editor) {
        if (editor.isDisposed()) return;
        Document document = editor.getDocument();
        long stamp = document.getModificationStamp();
        var calls = ColorCalls.scan(document.getImmutableCharSequence());
        var model = editor.getInlayModel();
        model.execute(true, () -> {
            model.getInlineElementsInRange(0, document.getTextLength(), Swatch.class).forEach(Inlay::dispose);
            for (var call : calls) {
                model.addInlineElement(call.start(), false, new Swatch(call, stamp));
            }
        });
    }

    private static void choose(Editor editor, Swatch swatch) {
        var project = editor.getProject();
        if (editor.isDisposed() || project == null || project.isDisposed()) return;
        Document document = editor.getDocument();
        if (document.getModificationStamp() != swatch.stamp()) return;
        var call = swatch.call();
        Color chosen = ColorChooserService.getInstance().showDialog(project, editor.getContentComponent(),
                "OpenCV Color (" + call.order() + ")", call.color(), false,
                List.of(new ColorPickerListener() {
                    // A listener makes CLion present Choose instead of copying the hex value.
                    @Override public void colorChanged(Color color) {}
                    @Override public void closed(Color color) {}
                }), false);
        if (chosen == null || chosen.equals(call.color()) || editor.isDisposed() || project.isDisposed()
                || document.getModificationStamp() != swatch.stamp()
                || !FileDocumentManager.getInstance().requestWriting(document, project)) return;

        WriteCommandAction.runWriteCommandAction(project, "Change OpenCV Color", null, () -> {
            if (document.getModificationStamp() == swatch.stamp()) {
                String text = call.replacement(document.getImmutableCharSequence(), chosen);
                document.replaceString(call.channels().getFirst().start(), call.end(), text);
            }
        });
    }

    private record Swatch(ColorCalls.Call call, long stamp) implements EditorCustomElementRenderer {
        @Override
        public int calcWidthInPixels(Inlay inlay) {
            return JBUI.scale(18);
        }

        @Override
        public void paint(Inlay inlay, Graphics graphics, Rectangle target,
                          com.intellij.openapi.editor.markup.TextAttributes attributes) {
            var icon = new ColorIcon(12, call.color(), true);
            icon.paintIcon(inlay.getEditor().getContentComponent(), graphics, target.x + JBUI.scale(2),
                    target.y + (target.height - icon.getIconHeight()) / 2);
        }
    }
}
