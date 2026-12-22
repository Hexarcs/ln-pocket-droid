package br.hexarcs.lnpocketdroid;

import android.app.Activity;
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
