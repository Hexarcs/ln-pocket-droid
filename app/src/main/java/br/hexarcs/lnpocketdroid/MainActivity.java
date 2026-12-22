package br.hexarcs.lnpocketdroid;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private EditText urlField, passwordField, apiKeyField;
    private TextView status;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }
        SharedPreferences p = Config.prefs(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("LN Pocket Droid");
        title.setTextSize(24);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Servidor LN Pocket nativo (só phoenixd) na porta 5000.\n"
                + "O phoenixd continua no proot/Termux; este app acha ele em 127.0.0.1:9740.");
        root.addView(sub);

        Button help = new Button(this);
        help.setText("Help — instalar phoenixd no Termux");
        help.setOnClickListener(v -> showHelp());
        root.addView(help);

        urlField = field("URL do phoenixd", p.getString(Config.KEY_URL, Config.DEFAULT_URL), false);
        passwordField = field("Senha LIMITED do phoenixd (http-password-limited-access)",
                p.getString(Config.KEY_PASSWORD, ""), true);
        apiKeyField = field("API key do LN Pocket (invente uma forte; mesma no POS)",
                p.getString(Config.KEY_API_KEY, ""), true);
        root.addView(label("URL do phoenixd"));
        root.addView(urlField);
        root.addView(label("Senha LIMITED do phoenixd — nunca a senha full"));
        root.addView(passwordField);
        root.addView(label("API key (você inventa; mesma chave no POS)"));
        root.addView(apiKeyField);

        Button save = new Button(this);
        save.setText("Salvar");
        save.setOnClickListener(v -> { save(); toast("Salvo"); });
        root.addView(save);

        Button start = new Button(this);
        start.setText("Iniciar servidor (porta 5000)");
        start.setOnClickListener(v -> {
            save();
            if (Config.password(this).isEmpty() || Config.apiKey(this).isEmpty()) {
                toast("Preencha a senha limited e a API key");
                return;
            }
            Intent i = new Intent(this, ServerService.class);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
            else startService(i);
            status.setText("Servidor iniciando em http://0.0.0.0:5000\n"
                    + "No POS use http://IP-DESTE-CELULAR:5000 + a API key.\n"
                    + "Teste: GET /health");
        });
        root.addView(start);

        Button stop = new Button(this);
        stop.setText("Parar servidor");
        stop.setOnClickListener(v -> {
            stopService(new Intent(this, ServerService.class));
            status.setText("Servidor parado.");
        });
        root.addView(stop);

        status = new TextView(this);
        status.setText(ServerService.running
                ? "Servidor rodando na porta 5000."
                : "Servidor parado.");
        root.addView(status);

        TextView warn = new TextView(this);
        warn.setText("\nSegurança: use só a senha LIMITED do phoenixd aqui. "
                + "Nunca exponha a porta 5000 nem a 9740 direto na internet; "
                + "rede local ou Tailscale, com API key forte.");
        root.addView(warn);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);
    }

    private void showHelp() {
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(pad, pad, pad, pad);

        TextView intro = new TextView(this);
        intro.setText("O Termux recomendável é o do F-Droid; o da loja funciona em alguns celulares. "
                + "Toque num botão para copiar os comandos e cole no Termux. "
                + "O botão 1 roda no Termux; os botões 2 e 3, dentro do Debian (proot). "
                + "Nunca cole sua seed nem a senha full em chat/print.");
        layout.addView(intro);

        helpButton(layout, "1. Instalar proot Debian (no Termux)",
                "termux-wake-lock\n"
                        + "pkg install -y proot-distro\n"
                        + "proot-distro install debian\n"
                        + "proot-distro login debian");
        helpButton(layout, "2. Instalar phoenixd (dentro do Debian)",
                "apt update && apt install -y wget unzip curl\n"
                        + "cd ~\n"
                        + "wget https://github.com/ACINQ/phoenixd/releases/download/v0.9.5/phoenixd-0.9.5-linux-arm64.zip\n"
                        + "unzip -j phoenixd-0.9.5-linux-arm64.zip\n"
                        + "chmod +x phoenixd phoenix-cli\n"
                        + "mkdir -p ~/.phoenix\n"
                        + "./phoenixd --agree-to-terms-of-service");
        helpButton(layout, "3. Ver a chave LIMITED (dentro do Debian)",
                "grep '^http-password-limited-access=' ~/.phoenix/phoenix.conf");

        TextView note = new TextView(this);
        note.setText("\nO botão 3 mostra só a senha limited (a que vai neste app), "
                + "sem expor a senha full na tela. Copie o valor depois do '=' "
                + "para o campo \"Senha LIMITED\" aqui no app.");
        layout.addView(note);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(layout, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(this)
                .setTitle("Help — phoenixd no Termux")
                .setView(scroll)
                .setPositiveButton("Fechar", null)
                .show();
    }

    private void helpButton(LinearLayout layout, String title, String command) {
        Button b = new Button(this);
        b.setText(title + "\n(toque para copiar)");
        b.setAllCaps(false);
        b.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("comando ln-pocket-droid", command));
                toast("Comando copiado — cole no Termux");
            }
        });
        layout.addView(b);

        TextView code = new TextView(this);
        code.setText(command);
        code.setTextIsSelectable(true);
        code.setTypeface(android.graphics.Typeface.MONOSPACE);
        code.setTextSize(12);
        code.setPadding(0, 4, 0, 20);
        layout.addView(code);
    }

    private TextView label(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setPadding(0, 24, 0, 4);
        return t;
    }

    private EditText field(String hint, String value, boolean secret) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value == null ? "" : value);
        e.setSingleLine(true);
        if (secret) {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        }
        return e;
    }

    private void save() {
        Config.prefs(this).edit()
                .putString(Config.KEY_URL, urlField.getText().toString().trim())
                .putString(Config.KEY_PASSWORD, passwordField.getText().toString())
                .putString(Config.KEY_API_KEY, apiKeyField.getText().toString())
                .apply();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
