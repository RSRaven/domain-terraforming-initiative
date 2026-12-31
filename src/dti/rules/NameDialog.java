package dti.rules;

import com.fs.starfarer.api.campaign.BaseCustomUIPanelPlugin;
import com.fs.starfarer.api.campaign.CustomUIPanelPlugin;
import com.fs.starfarer.api.campaign.CustomVisualDialogDelegate;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.impl.campaign.procgen.MarkovNames;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.CutStyle;
import com.fs.starfarer.api.ui.Fonts;
import com.fs.starfarer.api.ui.TextFieldAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import org.lwjgl.input.Keyboard;

import java.util.function.Consumer;

/**
 * Asks for the name of a new colony or planet, as the base game does before it founds one on a planet: a name to start with,
 * Generate name, Confirm and Cancel. Nothing happens before Confirm. The base game's own dialog is not in its API, and in
 * showCustomDialog the space bar presses Confirm.
 */
final class NameDialog extends BaseCustomUIPanelPlugin implements CustomVisualDialogDelegate {
    private static final float WIDTH = 520f, HEIGHT = 140f;
    private static final String CONFIRM = "confirm", CANCEL = "cancel", GENERATE = "generate";
    private static final float BUTTON_W = 125f, BUTTON_H = 25f;

    private final String label, note, suggested;
    private final Consumer<String> named;
    private DialogCallbacks callbacks;
    private TextFieldAPI field;
    private ButtonAPI confirm;
    /** The confirmed name; null while the dialog is open and after Cancel. */
    private String name;

    private NameDialog(String label, String note, String suggested, Consumer<String> named) {
        this.label = label;
        this.note = note;
        this.suggested = suggested;
        this.named = named;
    }

    /** For a new colony. Runs {@code named} with the name when the player confirms one; not at all when the player cancels. */
    static void show(InteractionDialogAPI dialog, String suggested, Consumer<String> named) {
        show(dialog, "Colony name:", "You can change it later: click the name on the colony screen.", suggested, named);
    }

    static void show(InteractionDialogAPI dialog, String label, String note, String suggested, Consumer<String> named) {
        dialog.showCustomVisualDialog(WIDTH, HEIGHT, new NameDialog(label, note, suggested, named));
    }

    @Override
    public void init(CustomPanelAPI panel, DialogCallbacks callbacks) {
        this.callbacks = callbacks;
        TooltipMakerAPI title = panel.createUIElement(140f, 28f, false);
        title.setParaFont(Fonts.INSIGNIA_LARGE);
        title.addPara(label, Misc.getBasePlayerColor(), 4f);
        panel.addUIElement(title).inTL(5f, 12f);
        TooltipMakerAPI input = panel.createUIElement(360f, 28f, false);
        field = input.addTextField(350f, 28f, Fonts.INSIGNIA_LARGE, 0f);
        field.setText(suggested);
        field.grabFocus(false);
        panel.addUIElement(input).inTL(145f, 12f);
        TooltipMakerAPI below = panel.createUIElement(WIDTH - 10f, 20f, false);
        below.addPara(note, Misc.getGrayColor(), 0f);
        panel.addUIElement(below).inTL(5f, 58f);
        float y = HEIGHT - BUTTON_H - 10f;
        button(panel, "Generate name", GENERATE, BUTTON_W + 50f, 10f, y);
        // While the field has the focus it takes the first Enter or Escape itself.
        confirm = button(panel, "Confirm", CONFIRM, BUTTON_W, WIDTH - 2f * (BUTTON_W + 10f), y);
        confirm.setShortcutNoHighlight(Keyboard.KEY_RETURN);
        button(panel, "Cancel", CANCEL, BUTTON_W, WIDTH - BUTTON_W - 10f, y).setShortcutNoHighlight(Keyboard.KEY_ESCAPE);
    }

    private static ButtonAPI button(CustomPanelAPI panel, String text, String id, float width, float x, float y) {
        TooltipMakerAPI el = panel.createUIElement(width + 5f, BUTTON_H, false);
        el.setButtonFontOrbitron20();
        ButtonAPI b = el.addButton(text, id, Misc.getBasePlayerColor(), Misc.getDarkPlayerColor(), Alignment.MID, CutStyle.ALL, width, BUTTON_H, 0f);
        // The game puts what an element holds 5 px to the right.
        panel.addUIElement(el).inTL(x - 5f, y);
        return b;
    }

    @Override
    public void buttonPressed(Object id) {
        if (GENERATE.equals(id)) {
            generate();
            return;
        }
        if (CONFIRM.equals(id)) {
            name = field.getText().trim();
        }
        callbacks.dismissDialog();
    }

    private void generate() {
        MarkovNames.loadIfNeeded();
        for (int i = 0; i < 20; i++) {
            MarkovNames.MarkovNameResult r = MarkovNames.generate(null);
            if (r == null || r.name.toLowerCase().startsWith("the ")) continue;
            field.setText(r.name);
            return;
        }
    }

    @Override
    public void advance(float amount) {
        confirm.setEnabled(!field.getText().trim().isEmpty());
    }

    @Override
    public void reportDismissed(int option) {
        String n = name;
        name = null;
        if (n != null) named.accept(n);
    }

    @Override
    public CustomUIPanelPlugin getCustomPanelPlugin() {
        return this;
    }

    @Override
    public float getNoiseAlpha() {
        return 0f;
    }
}
