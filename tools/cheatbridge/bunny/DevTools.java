package bunny;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.util.DisplayMetrics;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewConfiguration;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static bunny.CheatBridge.GRASS;
import static bunny.CheatBridge.GRASS_LIT;
import static bunny.CheatBridge.INK;
import static bunny.CheatBridge.INK_DIM;
import static bunny.CheatBridge.OUTLINE;
import static bunny.CheatBridge.PANEL;
import static bunny.CheatBridge.PANEL_DARK;
import static bunny.CheatBridge.BUTTON;
import static bunny.CheatBridge.PANEL_LIT;
import static bunny.CheatBridge.SCRIM;
import static bunny.CheatBridge.applyTextSize;
import static bunny.CheatBridge.icon;
import static bunny.CheatBridge.panel;
import static bunny.CheatBridge.panelBig;
import static bunny.CheatBridge.px;
import static bunny.CheatBridge.sprite;
import static bunny.CheatBridge.text;
import static bunny.CheatBridge.tr;

/**
 * As ferramentas de quem faz mod, dentro do jogo: reiniciar (os mods sao lidos
 * de novo da pasta) e o Editor de C#.
 *
 * O Editor e um painel no pe da tela, e nao uma janela por cima: o jogo segue
 * visivel e tocavel acima dele. Em tela cheia ele cobre o jogo e o congela
 * (o jogo so volta a andar quando o Editor minimiza ou fecha). Ele abre pelo
 * botao do Mod Menu; minimizado, fica um icone flutuante que o reabre como
 * estava (janela ou tela cheia), e o X fecha e tira o icone. Com o teclado
 * aberto, o painel sobe junto e
 * fica logo acima dele — sem a tela cheia de edicao que o Android poe no lugar
 * do jogo quando o aparelho esta deitado (IME_FLAG_NO_EXTRACT_UI), e sem
 * empurrar a tela do jogo para cima (SOFT_INPUT_ADJUST_NOTHING enquanto ele
 * esta aberto).
 */
final class DevTools {

    private DevTools() { }

    // ============================== botoes do Mod Menu ==============================

    /** O quadro do meio da tira de carregamento: o icone do "Reiniciar" parado. */
    private static Bitmap sRestartIcon;

    static Bitmap restartIcon(Activity a) {
        if (sRestartIcon == null) {
            Bitmap strip = sprite(a, "spr_loading");
            if (strip != null) {
                int size = strip.getWidth();
                sRestartIcon = Bitmap.createBitmap(strip, 0, size * (strip.getHeight() / size / 2), size, size);
            }
        }
        return sRestartIcon;
    }

    /**
     * Uma linha com "Reiniciar" e "Editor", embaixo das horas do dia. Cada um
     * pode ser desligado em Config > Desenvolvedor; sobrando um, ele ocupa a
     * linha, e sem nenhum a linha nem aparece.
     */
    static View menuButtons(final Activity act) {
        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        if (!CheatBridge.sRestartOn && !CheatBridge.sEditorOn) {
            col.setVisibility(View.GONE);
            return col;
        }
        if (CheatBridge.sEditorOn) {
            FrameLayout console = new FrameLayout(act);
            console.setBackground(CheatBridge.actionBackground(act, false));
            console.setContentDescription(tr("CSharpEditor"));
            console.addView(consoleBadge(act, 10), new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
            console.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openConsole(act); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(act, 44), px(act, 30));
            lp.topMargin = px(act, 4);
            col.addView(console, lp);
        }
        if (CheatBridge.sRestartOn) {
            FrameLayout restart = new FrameLayout(act);
            restart.setBackground(CheatBridge.actionBackground(act, false));
            restart.setContentDescription(tr("Restart"));
            restart.addView(icon(act, restartIcon(act), 20), new FrameLayout.LayoutParams(
                px(act, 20), px(act, 20), Gravity.CENTER));
            restart.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { confirmRestart(act); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(act, 44), px(act, 30));
            lp.topMargin = px(act, 4);
            col.addView(restart, lp);
        }
        return col;
    }

    /** "</>" na fonte do jogo, o simbolo do console. */
    private static TextView consoleBadge(Activity act, float size) {
        TextView t = text(act, "</>", size, GRASS_LIT);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    /** Botao com a cara dos do menu: icone e rotulo num painel. */
    private static LinearLayout pill(Activity act, View iconView, String label, int fill) {
        return pill(act, iconView, label, fill, 11f);
    }

    private static LinearLayout pill(Activity act, View iconView, String label, int fill, float size) {
        LinearLayout b = new LinearLayout(act);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER);
        b.setBackground(fill == BUTTON ? CheatBridge.actionBackground(act, false) : panel(act, fill, OUTLINE));
        int side = size < 11f ? 3 : 7;
        b.setPadding(px(act, side), 0, px(act, side), 0);
        if (iconView != null) b.addView(iconView);
        if (label != null) {
            TextView t = text(act, label, size, INK);
            t.setSingleLine(true);
            t.setPadding(iconView != null ? px(act, 4) : 0, 0, 0, 0);
            b.addView(t);
        }
        b.setClickable(true);
        return b;
    }

    // ================================== reiniciar ==================================
    //
    // O jogo le os mods UMA vez, ao subir. Reiniciar e fechar o processo do jogo
    // e abrir de novo — a RestartActivity do launcher (outro processo) espera
    // este morrer e abre a GameActivity, que carrega os mods da pasta outra vez.
    // Salvar antes e pedido ao nativo: o save do jogo so roda na thread dele.

    private static final long RESTART_POLL_MS = 100;
    private static final long RESTART_TIMEOUT_MS = 30000;
    private static View sRestartDialog;

    static void confirmRestart(final Activity act) {
        if (sRestartDialog != null) return;
        final boolean inWorld = CheatBridge.nInWorld();

        final FrameLayout scrim = new FrameLayout(act);
        scrim.setBackgroundColor(SCRIM);
        scrim.setClickable(true);   // o toque no escuro nao vai ao jogo

        final LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(panelBig(act, PANEL, OUTLINE));
        card.setPadding(px(act, 16), px(act, 14), px(act, 16), px(act, 14));
        card.setClickable(true);

        LinearLayout head = new LinearLayout(act);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(icon(act, restartIcon(act), 30));
        TextView title = text(act, tr("RestartGame"), 16, INK);
        title.setPadding(px(act, 8), 0, 0, 0);
        head.addView(title);
        card.addView(head);

        TextView msg = text(act, inWorld
            ? tr("RestartGameUnsavedWarning")
            : tr("RestartGameDescription"), 11, INK_DIM);
        msg.setPadding(0, px(act, 10), 0, px(act, 12));
        card.addView(msg);

        LinearLayout buttons = new LinearLayout(act);
        buttons.setGravity(Gravity.END);
        if (inWorld) {
            View save = pill(act, null, tr("SaveAndRestart"), GRASS);
            save.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { startRestart(act, card, true); }
            });
            buttons.addView(save, buttonParams(act));
        }
        View plain = pill(act, null, inWorld ? tr("JustRestart") : tr("Restart"), PANEL_LIT);
        plain.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startRestart(act, card, false); }
        });
        buttons.addView(plain, buttonParams(act));
        View cancel = pill(act, null, tr("Cancel"), BUTTON);
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeRestartDialog(); }
        });
        buttons.addView(cancel, buttonParams(act));
        card.addView(buttons);

        int width = Math.min(px(act, 460), act.getResources().getDisplayMetrics().widthPixels - px(act, 40));
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(width, FrameLayout.LayoutParams.WRAP_CONTENT);
        cl.gravity = Gravity.CENTER;
        scrim.addView(card, cl);
        act.addContentView(scrim, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        sRestartDialog = scrim;
    }

    private static LinearLayout.LayoutParams buttonParams(Activity act) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, px(act, 30));
        lp.leftMargin = px(act, 6);
        return lp;
    }

    private static void closeRestartDialog() {
        if (sRestartDialog == null) return;
        ViewGroup parent = (ViewGroup) sRestartDialog.getParent();
        if (parent != null) parent.removeView(sRestartDialog);
        sRestartDialog = null;
    }

    /** Troca o cartao pela animacao de carregamento e espera o nativo dizer que pode fechar. */
    private static void startRestart(final Activity act, LinearLayout card, boolean save) {
        card.removeAllViews();
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.addView(new CheatBridge.LoadingStrip(act));
        final TextView status = text(act, save ? tr("SavingPlayerAndWorld") : tr("Restarting"), 12, INK);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, px(act, 8), 0, 0);
        card.addView(status);
        saveConsoleState(act);

        CheatBridge.nRequestRestart(save);
        final long start = SystemClock.uptimeMillis();
        final Handler h = new Handler(Looper.getMainLooper());
        h.post(new Runnable() {
            @Override public void run() {
                boolean ready;
                try { ready = CheatBridge.nRestartReady(); } catch (Throwable t) { ready = true; }
                if (ready) { status.setText(tr("Restarting")); h.postDelayed(new Runnable() {
                    @Override public void run() { relaunch(act); }
                }, 60); return; }
                if (SystemClock.uptimeMillis() - start > RESTART_TIMEOUT_MS) {
                    // O quadro do jogo nao andou (travou, ou esta pausado no
                    // fundo): reinicia sem o save, que e o que ainda da.
                    status.setText(tr("RestartNoResponse"));
                    h.postDelayed(new Runnable() {
                        @Override public void run() { relaunch(act); }
                    }, 1200);
                    return;
                }
                h.postDelayed(this, RESTART_POLL_MS);
            }
        });
    }

    /**
     * Abre a RestartActivity no processo do launcher e fecha este. O
     * startActivity volta depois que o sistema registrou o pedido, entao
     * matar o processo logo em seguida nao o perde.
     */
    static void relaunch(Activity act) {
        try {
            Intent i = new Intent();
            i.setClassName(act.getPackageName(), "dev.bunnyloader.RestartActivity");
            i.putExtra("pid", Process.myPid());
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            act.startActivity(i);
            act.overridePendingTransition(0, 0);
        } catch (Throwable t) {
            CheatBridge.toast(act, tr("RestartFailed", t));
            closeRestartDialog();
            return;
        }
        Process.killProcess(Process.myPid());
        System.exit(0);
    }

    // =================================== console ===================================

    private static final String PREFS = "bunny_console";
    private static final int MAX_HISTORY = 60;
    /** Linhas da saida guardadas; passando disso, a saida recomeca das ultimas. */
    private static final int MAX_LINES = 700, KEEP_LINES = 450;
    private static final long POLL_MS = 120;
    private static final long SUGGEST_DELAY_MS = 250;

    // Cores da saida, por especie (Console.h no nativo).
    private static final int C_INPUT = 0xFFE8ECFF, C_PROMPT = 0xFF8A95C8, C_RESULT = 0xFFFFFFFF,
        C_ERROR = 0xFFFF7A7A, C_PRINT = 0xFFFFE08A, C_LOG = 0xFF9FB0E8, C_WARN = 0xFFFFB35C,
        C_HINT = 0xFF8A95C8;

    // A saida e o historico valem a partida inteira: fechar e abrir o console
    // mostra o que ja estava la. O historico (e o rascunho) vao tambem para o
    // disco, e sobrevivem ao "Reiniciar".
    private static final SpannableStringBuilder sOutput = new SpannableStringBuilder();
    private static int sOutputLines;
    private static ArrayList<String> sHistory;
    private static Console sConsole;
    private static View sFloatIcon;

    static void openConsole(Activity act) {
        if (!CheatBridge.sEditorOn) return;
        if (CheatBridge.sOverlay != null) CheatBridge.sOverlay.setVisibility(View.GONE);
        if (sConsole != null) {
            sConsole.show();
            return;
        }
        loadHistory(act);
        sConsole = new Console(act);
        sConsole.show();
    }

    private static void saveConsoleState(Activity act) {
        if (sConsole != null) sConsole.saveDraft();
        saveHistory(act);
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static void loadHistory(Activity act) {
        if (sHistory != null) return;
        sHistory = new ArrayList<String>();
        try {
            String all = prefs(act).getString("history", "");
            if (all.length() > 0) {
                for (String s : all.split("\u0001", -1)) if (s.length() > 0) sHistory.add(s);
            }
        } catch (Throwable t) { /* sem historico */ }
    }

    private static void saveHistory(Activity act) {
        if (sHistory == null) return;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < sHistory.size(); i++) {
            if (i > 0) b.append('\u0001');
            b.append(sHistory.get(i));
        }
        try { prefs(act).edit().putString("history", b.toString()).apply(); } catch (Throwable t) { }
    }

    private static String helpText() {
        return tr("EditorHelp");
    }

    /** Uma entrada da saida: especie (o 1o caractere, como no nativo) e texto. */
    private static void appendEntry(char kind, String body) {
        int color;
        String prefix = null;
        int prefixColor = C_PROMPT;
        switch (kind) {
            case 'i': color = C_INPUT; prefix = "› "; break;
            case 'r': color = C_RESULT; prefix = "← "; break;
            case 'x': color = C_ERROR; prefix = "× "; prefixColor = C_ERROR; break;
            case 'p': color = C_PRINT; prefix = "chat: "; prefixColor = 0xFFB9A060; break;
            case 'w': color = C_WARN; break;
            case 'e': color = C_ERROR; break;
            case 'h': color = C_HINT; break;
            default:  color = C_LOG; break;
        }
        if (sOutput.length() > 0) sOutput.append('\n');
        if (prefix != null) span(prefix, prefixColor);
        span(body, color);
        sOutputLines += 1;
        for (int i = 0; i < body.length(); i++) if (body.charAt(i) == '\n') sOutputLines++;
    }

    private static void span(String s, int color) {
        int start = sOutput.length();
        sOutput.append(s);
        sOutput.setSpan(new ForegroundColorSpan(color), start, sOutput.length(),
            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    /** Passou do teto: fica so o fim. */
    private static boolean trimOutput() {
        if (sOutputLines <= MAX_LINES) return false;
        int drop = sOutputLines - KEEP_LINES, at = 0;
        while (drop > 0 && at < sOutput.length()) {
            if (sOutput.charAt(at) == '\n') drop--;
            at++;
        }
        sOutput.delete(0, at);
        sOutputLines = KEEP_LINES;
        return true;
    }

    /** O painel do console. Um por partida; fechar so o tira da tela. */
    private static final class Console implements KeyboardListener {
        final Activity act;
        final LinearLayout panel;
        final View body;
        final TextView output;
        final ScrollView outputScroll;
        final EditText editor;
        final HorizontalScrollView suggestScroll;
        final LinearLayout suggestRow;
        final TextView fullButton;
        final Handler handler = new Handler(Looper.getMainLooper());
        int suggestSerial;
        boolean skipSuggest;
        KeyboardWatcher keyboard;
        int keyboardHeight;
        int savedSoftInput = -1;
        boolean fullscreen;
        boolean showing;
        int historyIndex = -1;
        String scratch = "";
        ValueAnimator slide;
        FrameLayout.LayoutParams layout;

        private final Runnable poll = new Runnable() {
            @Override public void run() {
                pullOutput();
                if (showing) handler.postDelayed(this, POLL_MS);
            }
        };

        private final Runnable suggest = new Runnable() {
            @Override public void run() { requestSuggestions(); }
        };

        private final Runnable edited = new Runnable() {
            @Override public void run() { scheduleSuggestions(); }
        };

        Console(final Activity a) {
            act = a;
            panel = new LinearLayout(a);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setBackground(panelBig(a, PANEL, OUTLINE));
            panel.setPadding(px(a, 8), px(a, 6), px(a, 8), px(a, 8));
            // Toque no painel e do painel: sem isto, o espaco entre as partes
            // deixava o toque atravessar para o jogo.
            panel.setClickable(true);

            // ---- topo ----
            LinearLayout head = new LinearLayout(a);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            TextView badge = consoleBadge(a, 12);
            badge.setBackground(panel(a, PANEL_DARK, OUTLINE));
            badge.setPadding(px(a, 6), 0, px(a, 6), 0);
            head.addView(badge, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, px(a, 26)));
            TextView title = text(a, tr("CSharpEditor"), 13, INK);
            title.setSingleLine(true);
            title.setPadding(px(a, 8), 0, px(a, 6), 0);
            head.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            head.addView(iconButton(a, arrow(a, -90), tr("Previous"), new Runnable() {
                @Override public void run() { history(-1); }
            }));
            head.addView(iconButton(a, arrow(a, 90), tr("Next"), new Runnable() {
                @Override public void run() { history(+1); }
            }));
            head.addView(textButton(a, tr("Clear"), BUTTON, new Runnable() {
                @Override public void run() { clearOutput(); }
            }));
            if (CheatBridge.sRestartOn) {
                head.addView(iconButton(a, icon(a, restartIcon(a), 20), tr("Restart"), new Runnable() {
                    @Override public void run() { saveDraft(); hideKeyboard(); confirmRestart(act); }
                }));
            }
            fullButton = textButton(a, tr("Fullscreen"), BUTTON, new Runnable() {
                @Override public void run() { setFullscreen(!fullscreen); }
            });
            head.addView(fullButton);
            head.addView(textButton(a, "_", BUTTON, new Runnable() {
                @Override public void run() { minimize(); }
            }));
            head.addView(iconButton(a, icon(a, sprite(a, "ic_fechar"), 20), tr("Close"), new Runnable() {
                @Override public void run() { close(); }
            }));
            panel.addView(head, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, px(a, 28)));

            LinearLayout inner = new LinearLayout(a);
            inner.setOrientation(LinearLayout.VERTICAL);
            body = inner;

            // ---- saida ----
            output = new TextView(a);
            output.setTypeface(Typeface.MONOSPACE);
            applyTextSize(a, output, 7.5f);
            output.setTextColor(C_LOG);
            output.setTextIsSelectable(true);
            output.setPadding(px(a, 6), px(a, 4), px(a, 6), px(a, 4));
            outputScroll = new ScrollView(a);
            outputScroll.setBackground(panel(a, PANEL_DARK, OUTLINE));
            outputScroll.setFillViewport(true);
            outputScroll.addView(output);
            LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
            ol.topMargin = px(a, 5);
            inner.addView(outputScroll, ol);
            outputScroll.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override public void onLayoutChange(View v, int left, int top, int right, int bottom,
                        int oldLeft, int oldTop, int oldRight, int oldBottom) {
                    int oldHeight = oldBottom - oldTop;
                    if (oldHeight == 0 || bottom - top == oldHeight) return;
                    if (outputScroll.getScrollY() + oldHeight >= output.getHeight() - px(act, 8)) scrollToEnd();
                }
            });

            suggestRow = new LinearLayout(a);
            suggestRow.setOrientation(LinearLayout.HORIZONTAL);
            suggestRow.setGravity(Gravity.CENTER_VERTICAL);
            suggestScroll = new HorizontalScrollView(a);
            suggestScroll.setHorizontalScrollBarEnabled(false);
            suggestScroll.addView(suggestRow, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.MATCH_PARENT));
            suggestScroll.setVisibility(View.GONE);
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, px(a, 24));
            sl.topMargin = px(a, 5);
            inner.addView(suggestScroll, sl);

            // ---- editor + rodar ----
            LinearLayout editRow = new LinearLayout(a);
            editRow.setOrientation(LinearLayout.HORIZONTAL);
            editor = new EditText(a);
            editor.setTypeface(Typeface.MONOSPACE);
            applyTextSize(a, editor, 8.5f);
            editor.setTextColor(INK);
            editor.setHintTextColor(C_HINT);
            editor.setHint("player.statLife = 500");
            editor.setBackground(panel(a, PANEL_DARK, OUTLINE));
            editor.setPadding(px(a, 6), px(a, 4), px(a, 6), px(a, 4));
            editor.setGravity(Gravity.TOP | Gravity.START);
            // Codigo: sem corretor, sem sugestao, varias linhas. E sem a tela
            // cheia de edicao do Android no aparelho deitado.
            editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            CheatBridge.noAutofill(editor);
            editor.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN
                | EditorInfo.IME_ACTION_NONE);
            editor.setHorizontallyScrolling(false);
            editor.setMinLines(2);
            editor.setMaxLines(5);
            editor.setVerticalScrollBarEnabled(true);
            editor.setText(prefs(a).getString("draft", ""));
            editor.setSelection(editor.getText().length());
            editor.addTextChangedListener(new CodeWatcher(editor, edited));
            editor.setOnKeyListener(new View.OnKeyListener() {
                @Override public boolean onKey(View v, int keyCode, KeyEvent e) {
                    if (e.getAction() != KeyEvent.ACTION_DOWN) {
                        // Voltar com o teclado ja fechado: minimiza o console.
                        if (keyCode == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP
                            && keyboardHeight == 0) { minimize(); return true; }
                        return false;
                    }
                    // Teclado fisico: Ctrl+Enter roda.
                    if (keyCode == KeyEvent.KEYCODE_ENTER && e.isCtrlPressed()) { run(); return true; }
                    return false;
                }
            });
            editRow.addView(editor, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            // O play do launcher (ic_start): o mesmo desenho do botao Jogar.
            LinearLayout runButton = pill(a, icon(a, sprite(a, "ic_start"), 26), null, BUTTON);
            runButton.setContentDescription(tr("Run"));
            runButton.setMinimumWidth(px(a, 44));
            runButton.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { run(); }
            });
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT);
            rl.leftMargin = px(a, 6);
            editRow.addView(runButton, rl);
            LinearLayout.LayoutParams el = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            el.topMargin = px(a, 5);
            inner.addView(editRow, el);

            panel.addView(inner, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

            layout = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, restingHeight());
            layout.gravity = Gravity.BOTTOM;
            layout.leftMargin = px(a, 12);
            layout.rightMargin = px(a, 12);
            layout.bottomMargin = px(a, 8);
            a.addContentView(panel, layout);

            if (sOutput.length() == 0) {
                appendEntry('h', helpText());
            }
            output.setText(sOutput);
        }

        // ---- mostrar, esconder, recolher ----

        void show() {
            if (showing) return;
            showing = true;
            removeFloatIcon();
            place(0, false);
            panel.setVisibility(View.VISIBLE);
            // A tela do jogo nao sobe com o teclado: quem sobe e o painel.
            WindowManager.LayoutParams wl = act.getWindow().getAttributes();
            savedSoftInput = wl.softInputMode;
            act.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
                | (savedSoftInput & WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE));
            keyboard = new KeyboardWatcher(act, this);
            handler.post(poll);
            // Sem foco nem teclado ao abrir: o teclado cobria metade da tela
            // antes de a pessoa decidir escrever. Ele abre no toque no editor.
            scrollToEnd();
            updateFreeze();
        }

        /** O X fecha o painel e tira o icone; reabrir so pelo Mod Menu. */
        void close() {
            dismiss();
            removeFloatIcon();
        }

        /** O "_": o painel sai da tela e fica o icone do Editor no lugar. */
        void minimize() {
            dismiss();
            showFloatIcon(act);
        }

        private void dismiss() {
            if (!showing) return;
            showing = false;
            saveDraft();
            hideKeyboard();
            editor.clearFocus();
            if (keyboard != null) { keyboard.close(); keyboard = null; }
            if (slide != null) slide.cancel();
            keyboardHeight = 0;
            layout.bottomMargin = px(act, 8);
            layout.height = restingHeight();
            panel.setLayoutParams(layout);
            panel.setVisibility(View.GONE);
            if (savedSoftInput >= 0) act.getWindow().setSoftInputMode(savedSoftInput);
            handler.removeCallbacks(poll);
            updateFreeze();
        }

        /** Tela cheia cobre o jogo e o congela; a janela deixa ele andar. */
        void setFullscreen(boolean on) {
            fullscreen = on;
            fullButton.setText(on ? tr("Window") : tr("Fullscreen"));
            place(keyboardHeight, false);
            updateFreeze();
        }

        /** Congelado so enquanto o Editor esta na tela, em tela cheia. */
        void updateFreeze() {
            try { CheatBridge.nSetGameFrozen(showing && fullscreen); } catch (Throwable t) { }
        }

        void hideKeyboard() {
            InputMethodManager imm = (InputMethodManager) act.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(editor.getWindowToken(), 0);
        }

        // ---- o painel acompanha o teclado ----

        /** Altura com o teclado fechado: pouco menos da metade da tela. */
        int restingHeight() {
            return Math.round(screenHeight() * 0.46f);
        }

        int screenHeight() {
            View decor = act.getWindow().getDecorView();
            int h = decor.getHeight();
            return h > 0 ? h : act.getResources().getDisplayMetrics().heightPixels;
        }

        /** O teclado mudou de altura (0 = fechado): o painel vai para cima dele. */
        @Override public void onKeyboard(int height) {
            keyboardHeight = height;
            place(height, true);
        }

        void place(int kb, boolean animate) {
            final int fromBottom = layout.bottomMargin, fromHeight = panel.getHeight() > 0 ? panel.getHeight() : layout.height;
            final int toBottom = fullscreen ? kb : kb + px(act, kb > 0 ? 4 : 8);
            int available = screenHeight() - toBottom - px(act, 8);
            final int toHeight = fullscreen ? screenHeight() - kb
                : Math.max(px(act, 90), Math.min(restingHeight(), available));
            layout.leftMargin = layout.rightMargin = fullscreen ? 0 : px(act, 12);
            if (slide != null) slide.cancel();
            if (!animate) {
                layout.bottomMargin = toBottom;
                layout.height = toHeight;
                panel.setLayoutParams(layout);
                scrollToEnd();
                return;
            }
            // Pela margem e pela altura, nao por translacao: a Activity do jogo
            // desenha por software, e View transladada so e redesenhada no
            // quadro antigo (o mesmo cuidado do botao do menu).
            slide = ValueAnimator.ofFloat(0f, 1f);
            slide.setDuration(140);
            slide.setInterpolator(new DecelerateInterpolator());
            slide.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator va) {
                    float f = (Float) va.getAnimatedValue();
                    layout.bottomMargin = Math.round(fromBottom + (toBottom - fromBottom) * f);
                    layout.height = Math.round(fromHeight + (toHeight - fromHeight) * f);
                    panel.setLayoutParams(layout);
                }
            });
            slide.start();
            panel.postDelayed(new Runnable() {
                @Override public void run() { scrollToEnd(); }
            }, 160);
        }

        // ---- rodar, historico, saida ----

        void run() {
            String code = editor.getText().toString();
            if (code.trim().length() == 0) return;
            handler.removeCallbacks(suggest);
            hideSuggestions();
            appendEntry('i', code);
            refreshOutput();
            if (sHistory.isEmpty() || !sHistory.get(sHistory.size() - 1).equals(code)) {
                sHistory.add(code);
                while (sHistory.size() > MAX_HISTORY) sHistory.remove(0);
                saveHistory(act);
            }
            historyIndex = -1;
            scratch = "";
            editor.setText("");
            saveDraft();
            try { CheatBridge.nConsoleRun(code); } catch (Throwable t) {
                appendEntry('x', tr("NativeCoreNoResponse", t));
                refreshOutput();
            }
        }

        void history(int step) {
            if (sHistory.isEmpty()) return;
            if (historyIndex < 0) {
                if (step > 0) return;
                scratch = editor.getText().toString();
                historyIndex = sHistory.size();
            }
            historyIndex += step;
            if (historyIndex < 0) historyIndex = 0;
            if (historyIndex >= sHistory.size()) {
                historyIndex = -1;
                editor.setText(scratch);
            } else {
                editor.setText(sHistory.get(historyIndex));
            }
            editor.setSelection(editor.getText().length());
        }

        void pullOutput() {
            String[] entries;
            try { entries = CheatBridge.nConsoleTake(); } catch (Throwable t) { return; }
            if (entries == null || entries.length == 0) return;
            boolean printed = false;
            for (String e : entries) {
                if (e == null || e.length() == 0) continue;
                if (e.charAt(0) == 'c') {
                    showSuggestions(e.substring(1));
                    continue;
                }
                appendEntry(e.charAt(0), e.substring(1));
                printed = true;
            }
            if (printed) refreshOutput();
        }

        void scheduleSuggestions() {
            handler.removeCallbacks(suggest);
            if (skipSuggest) {
                skipSuggest = false;
                hideSuggestions();
                return;
            }
            handler.postDelayed(suggest, SUGGEST_DELAY_MS);
        }

        void requestSuggestions() {
            Editable text = editor.getText();
            int cursor = editor.getSelectionEnd();
            if (cursor <= 0 || cursor != editor.getSelectionStart() || cursor > text.length()) {
                hideSuggestions();
                return;
            }

            char before = text.charAt(cursor - 1);
            if (!isIdentifier(before) && before != '.') {
                hideSuggestions();
                return;
            }

            suggestSerial++;
            try {
                CheatBridge.nConsoleComplete(text.toString(), cursor, suggestSerial);
            } catch (Throwable t) {
                hideSuggestions();
            }
        }

        void showSuggestions(String payload) {
            String[] lines = payload.split("\n", -1);
            int serial;
            try {
                serial = Integer.parseInt(lines[0]);
            } catch (NumberFormatException e) {
                return;
            }
            if (serial != suggestSerial) return;

            suggestRow.removeAllViews();
            for (int i = 1; i < lines.length; i++) {
                if (lines[i].length() < 2) continue;
                suggestRow.addView(suggestionChip(lines[i].charAt(0), lines[i].substring(1)));
            }

            boolean any = suggestRow.getChildCount() > 0;
            suggestScroll.setVisibility(any ? View.VISIBLE : View.GONE);
            if (any) suggestScroll.scrollTo(0, 0);
        }

        void hideSuggestions() {
            suggestSerial++;
            suggestRow.removeAllViews();
            suggestScroll.setVisibility(View.GONE);
        }

        void acceptSuggestion(char kind, String name) {
            Editable text = editor.getText();
            int cursor = Math.max(0, Math.min(editor.getSelectionEnd(), text.length()));
            int start = cursor;
            while (start > 0 && isIdentifier(text.charAt(start - 1))) start--;
            int end = cursor;
            while (end < text.length() && isIdentifier(text.charAt(end))) end++;

            String insert = kind == 'm' ? name + "(" : name;
            skipSuggest = true;
            text.replace(start, end, insert);
            editor.setSelection(start + insert.length());
            hideSuggestions();
        }

        private View suggestionChip(final char kind, final String name) {
            TextView chip = new TextView(act);
            chip.setTypeface(Typeface.MONOSPACE);
            applyTextSize(act, chip, 8f);
            chip.setText(kind == 'm' ? name + "()" : name);
            chip.setTextColor(suggestionColor(kind));
            chip.setSingleLine(true);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setBackground(panel(act, PANEL_DARK, OUTLINE));
            chip.setPadding(px(act, 8), 0, px(act, 8), 0);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { acceptSuggestion(kind, name); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT);
            lp.rightMargin = px(act, 4);
            chip.setLayoutParams(lp);
            return chip;
        }

        void refreshOutput() {
            trimOutput();
            output.setText(sOutput);
            scrollToEnd();
        }

        void clearOutput() {
            sOutput.clear();
            sOutputLines = 0;
            output.setText(sOutput);
        }

        void scrollToEnd() {
            // scrollTo, e nao fullScroll: o fullScroll leva o FOCO para baixo e o
            // teclado perdia o editor.
            outputScroll.post(new Runnable() {
                @Override public void run() {
                    outputScroll.scrollTo(0, Math.max(0, output.getHeight() - outputScroll.getHeight()));
                }
            });
        }

        void saveDraft() {
            try { prefs(act).edit().putString("draft", editor.getText().toString()).apply(); } catch (Throwable t) { }
        }

        private View iconButton(Activity a, View iconView, String description, final Runnable action) {
            FrameLayout b = new FrameLayout(a);
            b.setBackground(CheatBridge.actionBackground(a, false));
            b.setContentDescription(description);
            FrameLayout.LayoutParams il = new FrameLayout.LayoutParams(px(a, 20), px(a, 20));
            il.gravity = Gravity.CENTER;
            b.addView(iconView, il);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { action.run(); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(a, 30), px(a, 26));
            lp.leftMargin = px(a, 4);
            b.setLayoutParams(lp);
            return b;
        }

        private TextView textButton(Activity a, String label, int fill, final Runnable action) {
            TextView t = text(a, label, 10, INK);
            t.setGravity(Gravity.CENTER);
            t.setBackground(fill == BUTTON ? CheatBridge.actionBackground(a, false) : panel(a, fill, OUTLINE));
            t.setPadding(px(a, 8), 0, px(a, 8), 0);
            t.setMinWidth(px(a, 30));
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { action.run(); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, px(a, 26));
            lp.leftMargin = px(a, 4);
            t.setLayoutParams(lp);
            return t;
        }
    }

    private static boolean isIdentifier(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }

    private static int suggestionColor(char kind) {
        switch (kind) {
            case 'k': return 0xFFFFD24A;
            case 't':
            case 'n': return 0xFFFF9EDB;
            case 'm': return 0xFF7FD1FF;
            default: return INK;
        }
    }

    /** Lado do icone flutuante do Editor, o mesmo do coelho do Mod Menu. */
    private static final float FLOAT_SIZE = 40;

    /** O Editor minimizado: o toque o reabre, arrastar muda o lugar. */
    private static void showFloatIcon(final Activity act) {
        if (!CheatBridge.sEditorOn || sFloatIcon != null || (sConsole != null && sConsole.showing)) return;
        TextView b = consoleBadge(act, 16);
        b.setBackground(panel(act, PANEL, OUTLINE));
        b.setContentDescription(tr("CSharpEditor"));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(px(act, FLOAT_SIZE), px(act, FLOAT_SIZE));
        lp.gravity = Gravity.TOP | Gravity.START;
        DisplayMetrics m = act.getResources().getDisplayMetrics();
        // Ao lado do coelho, ou no centro se o Mod Menu estiver desligado.
        int x = CheatBridge.sMenuOn ? m.widthPixels / 2 + px(act, 30) : (m.widthPixels - lp.width) / 2;
        int y = px(act, 6);
        try {
            x = prefs(act).getInt("iconX", x);
            y = prefs(act).getInt("iconY", y);
        } catch (Throwable t) { }
        lp.leftMargin = clamp(x, 0, m.widthPixels - lp.width);
        lp.topMargin = clamp(y, 0, m.heightPixels - lp.height);
        b.setOnTouchListener(new FloatDrag(act, new Runnable() {
            @Override public void run() { openConsole(act); }
        }));
        act.addContentView(b, lp);
        sFloatIcon = b;
    }

    private static void removeFloatIcon() {
        if (sFloatIcon == null) return;
        ViewGroup parent = (ViewGroup) sFloatIcon.getParent();
        if (parent != null) parent.removeView(sFloatIcon);
        sFloatIcon = null;
    }

    private static int clamp(float v, int min, int max) {
        if (max < min) max = min;
        return Math.round(v < min ? min : v > max ? max : v);
    }

    /**
     * O icone flutuante: toque abre, arrastar leva junto (e lembra onde ficou).
     * Como o coelho do Mod Menu: move pelas margens, porque a Activity do jogo
     * desenha por software e View transladada nao e redesenhada no lugar novo.
     */
    private static final class FloatDrag implements View.OnTouchListener {
        private final Activity act;
        private final Runnable onTap;
        private final int touchSlop;
        private float x0, y0;
        private int m0x, m0y;
        private boolean dragging;

        FloatDrag(Activity a, Runnable tap) {
            act = a;
            onTap = tap;
            touchSlop = ViewConfiguration.get(a).getScaledTouchSlop();
        }

        @Override public boolean onTouch(View v, MotionEvent e) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x0 = e.getRawX();
                    y0 = e.getRawY();
                    m0x = lp.leftMargin;
                    m0y = lp.topMargin;
                    dragging = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - x0, dy = e.getRawY() - y0;
                    if (!dragging && Math.abs(dx) < touchSlop && Math.abs(dy) < touchSlop) return true;
                    dragging = true;
                    View parent = (View) v.getParent();
                    lp.leftMargin = clamp(m0x + dx, 0, parent.getWidth() - v.getWidth());
                    lp.topMargin = clamp(m0y + dy, 0, parent.getHeight() - v.getHeight());
                    v.setLayoutParams(lp);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (dragging) {
                        try {
                            prefs(act).edit().putInt("iconX", lp.leftMargin).putInt("iconY", lp.topMargin).apply();
                        } catch (Throwable t) { }
                    } else if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                        onTap.run();
                    }
                    return true;
                default:
                    return false;
            }
        }
    }

    /** As setas do menu, giradas: -90 aponta para cima, 90 para baixo. */
    private static View arrow(Activity a, float degrees) {
        ImageView v = icon(a, sprite(a, "ic_seta_dir"), 16);
        v.setRotation(degrees);
        return v;
    }

    // ================================ o teclado ================================

    /**
     * A altura do teclado, de qualquer versao do Android.
     *
     * Uma PopupWindow de largura zero e altura da tela, que o teclado
     * redimensiona (ADJUST_RESIZE, a dela); a diferenca entre a tela e a parte
     * visivel dela e o teclado. Funciona com a janela do jogo em tela cheia e
     * em ADJUST_NOTHING, que e justamente quando a janela do jogo nao sabe do
     * teclado.
     */
    /** Quem quer saber a altura do teclado (0 = fechado). */
    interface KeyboardListener {
        void onKeyboard(int height);
    }

    static final class KeyboardWatcher implements ViewTreeObserver.OnGlobalLayoutListener {
        private final Activity act;
        private final KeyboardListener listener;
        private final View probe;
        private final PopupWindow popup;
        private final Rect frame = new Rect();
        private int last = -1;

        KeyboardWatcher(Activity a, KeyboardListener l) {
            act = a;
            listener = l;
            probe = new View(a);
            popup = new PopupWindow(probe, 0, ViewGroup.LayoutParams.MATCH_PARENT);
            popup.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED);
            popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NEEDED);
            popup.setFocusable(false);
            popup.setTouchable(false);
            probe.getViewTreeObserver().addOnGlobalLayoutListener(this);
            final View decor = a.getWindow().getDecorView();
            decor.post(new Runnable() {
                @Override public void run() {
                    try {
                        if (!act.isFinishing()) popup.showAtLocation(decor, Gravity.NO_GRAVITY, 0, 0);
                    } catch (Throwable t) { /* sem medida: o painel fica no pe da tela */ }
                }
            });
        }

        @Override public void onGlobalLayout() {
            probe.getWindowVisibleDisplayFrame(frame);
            View decor = act.getWindow().getDecorView();
            int screen = decor.getHeight() > 0 ? decor.getHeight() : act.getResources().getDisplayMetrics().heightPixels;
            int kb = screen - frame.bottom;
            // A barra de navegacao que aparece junto nao e teclado.
            if (kb < screen / 8) kb = 0;
            if (kb != last) {
                last = kb;
                listener.onKeyboard(kb);
            }
        }

        void close() {
            probe.getViewTreeObserver().removeOnGlobalLayoutListener(this);
            try { popup.dismiss(); } catch (Throwable t) { }
        }
    }

    // ================================ o editor ================================

    /**
     * Recuo automatico e cores de sintaxe.
     *
     * Enter repete o recuo da linha de cima (e acrescenta dois espacos depois
     * de "{", "(" ou "["). As cores sao repintadas um instante depois da ultima
     * tecla, e nao a cada uma.
     */
    private static final class CodeWatcher implements TextWatcher {
        private static final Pattern TOKENS = Pattern.compile(
            "(//[^\\n]*|/\\*[\\s\\S]*?(?:\\*/|$))"
            + "|(\\$*\"\"\"[\\s\\S]*?(?:\"\"\"|$)"
            + "|(?:\\$@|@\\$|@)\"(?:\"\"|[^\"])*\"?"
            + "|\\$?\"(?:\\\\.|[^\"\\\\\\n])*\"?"
            + "|'(?:\\\\.|[^'\\\\\\n])*'?)"
            + "|\\b(0[xX][0-9a-fA-F_]+[uUlL]*|0[bB][01_]+[uUlL]*"
            + "|\\d[\\d_]*(?:\\.\\d[\\d_]*)?(?:[eE][+-]?\\d+)?[fFdDmMuUlL]*)\\b"
            + "|\\b(abstract|as|base|bool|break|byte|case|catch|char|checked|class|const|continue|"
            + "decimal|default|delegate|do|double|else|enum|event|explicit|extern|false|finally|fixed|"
            + "float|for|foreach|goto|if|implicit|in|int|interface|internal|is|lock|long|namespace|new|"
            + "null|object|operator|out|override|params|private|protected|public|readonly|ref|return|"
            + "sbyte|sealed|short|sizeof|stackalloc|static|string|struct|switch|this|throw|true|try|"
            + "typeof|uint|ulong|unchecked|unsafe|ushort|using|virtual|void|volatile|while|var|dynamic|"
            + "async|await|nameof|when|where|yield|record|with|and|or|not|get|set|init|nint|nuint)\\b"
            + "|\\b(player|print|Main|Player|Item|NPC|Projectile|Dust|Gore|Tile|WorldGen|Lighting|"
            + "Collision|Utils|Recipe|Chest|ItemID|NPCID|ProjectileID|BuffID|TileID|WallID|DustID|"
            + "SoundID|AmmoID|PrefixID|ModContent|ModLoader|Mod|ModItem|ModNPC|ModProjectile|ModPlayer|"
            + "ModBuff|ModTile|ModWall|ModSystem|ModDust|GlobalItem|GlobalNPC|GlobalProjectile|Vector2|"
            + "Vector3|Color|Rectangle|Point|MathHelper|SoundEngine|SoundStyle|Terraria|Microsoft|"
            + "System|Math)\\b");
        private static final int[] COLORS = {
            0,
            0xFF7F8AB8,   // comentario
            0xFF9CE37D,   // texto
            0xFF7FD1FF,   // numero
            0xFFFFD24A,   // palavra-chave
            0xFFFF9EDB,   // API do jogo e do Bunny Loader
        };
        private static final long DELAY_MS = 120;

        /** Marca das cores deste editor, para tirar so as nossas. */
        private static final class Hl extends ForegroundColorSpan {
            Hl(int c) { super(c); }
        }

        private final EditText editor;
        private final Runnable onEdit;
        private int indentAt = -1;
        private String indent;
        private boolean busy;
        private final Runnable paint = new Runnable() {
            @Override public void run() { colorize(); }
        };

        CodeWatcher(EditText e, Runnable edited) {
            editor = e;
            onEdit = edited;
            e.post(paint);
        }

        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

        @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
            if (busy || count != 1 || before != 0 || s.charAt(start) != '\n') return;
            int lineStart = start - 1;
            while (lineStart >= 0 && s.charAt(lineStart) != '\n') lineStart--;
            lineStart++;
            StringBuilder b = new StringBuilder();
            for (int i = lineStart; i < start && s.charAt(i) == ' '; i++) b.append(' ');
            int last = start - 1;
            while (last >= lineStart && s.charAt(last) == ' ') last--;
            if (last >= lineStart) {
                char c = s.charAt(last);
                if (c == '{' || c == '(' || c == '[') b.append("  ");
            }
            if (b.length() > 0) {
                indentAt = start + 1;
                indent = b.toString();
            }
        }

        @Override public void afterTextChanged(Editable e) {
            if (busy) return;
            if (indent != null && indentAt >= 0 && indentAt <= e.length()) {
                busy = true;
                e.insert(indentAt, indent);
                busy = false;
            }
            indent = null;
            indentAt = -1;
            editor.removeCallbacks(paint);
            editor.postDelayed(paint, DELAY_MS);
            if (onEdit != null) onEdit.run();
        }

        private void colorize() {
            Editable e = editor.getText();
            for (Hl h : e.getSpans(0, e.length(), Hl.class)) e.removeSpan(h);
            if (e.length() > 20000) return;   // colado enorme: sem cor, sem engasgo
            Matcher m = TOKENS.matcher(e);
            while (m.find()) {
                for (int g = 1; g < COLORS.length; g++) {
                    if (m.start(g) < 0) continue;
                    e.setSpan(new Hl(COLORS[g]), m.start(g), m.end(g), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                }
            }
        }
    }
}
