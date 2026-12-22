# LN Pocket Droid

LN Pocket nativo em Java (Android), **só phoenixd**. É o mesmo recorte do
[ln-pocket](https://github.com/Hexarcs/ln-pocket) Python — gerar invoice no
nó e expor por API — sem precisar de Python/proot pro servidor. O proot só
continua necessário pro **phoenixd** rodar no celular; este app acha ele em
`127.0.0.1:9740` (mesma rede local do aparelho).

Sem usuários, sem banco, sem frontend web: estado em memória, foreground
service com notificação, zero dependências.

## Como usar

1. Suba o phoenixd no proot/Termux como sempre (`~/phoenixd`).
2. Abra o LN Pocket Droid e preencha:
   - **URL do phoenixd**: `http://127.0.0.1:9740` (padrão)
   - **Senha LIMITED do phoenixd**: o `http-password-limited-access` do
     `~/.phoenix/phoenix.conf`. **Nunca a senha full** — a limited só cria
     invoice e consulta pagamento, não move fundos.
   - **API key**: você inventa uma forte. É a mesma chave que vai no POS
     (KIX Pocket POS / KIX Print POS).
3. Toque **Iniciar servidor**. Ele escuta na porta **5000**.
4. No POS, configure a URL `http://IP-DESTE-CELULAR:5000` e a API key.
   No mesmo aparelho, `http://127.0.0.1:5000` também funciona.

Teste rápido:

```bash
curl http://127.0.0.1:5000/health
curl -H "X-Api-Key: SUA_CHAVE" -H "Content-Type: application/json" \
  -d '{"out":false,"amount":21,"memo":"teste"}' \
  http://127.0.0.1:5000/api/v1/payments
```

## API (compatível com o ln-pocket Python)

| Rota | Auth | Resposta |
|---|---|---|
| `GET /health` | não | `{"ok":true,"backend":"phoenixd"}` |
| `POST /api/v1/payments` | `X-Api-Key` | `201 {"payment_hash","payment_request"}` |
| `GET /api/v1/payments` | `X-Api-Key` | `{"data":[...]}` últimas 50 |
| `GET /api/v1/payments/{hash}` | `X-Api-Key` | `{"paid":bool,"payment_hash","amount","memo"}` |

Só recebe: `out=true` é recusado com 400. Chave errada: 401. Erro no nó: 502.

## Segurança

- Só a senha **limited** do phoenixd entra no app. A full não sai do
  `phoenix.conf` (exceto pra máquina-cofre, se você usar LNbits).
- Nunca exponha a porta 5000 nem a 9740 direto na internet. Rede local ou
  Tailscale, API key forte.
- Config fica em SharedPreferences simples do app (como no Pocket POS):
  trate o aparelho do caixa como aparelho do caixa.
- Desative a otimização de bateria pro app se o Android matar o serviço.

## Build

Android Studio ou linha de comando, zero dependências:

```bash
./gradlew assembleDebug
```

APK em `app/build/outputs/apk/debug/app-debug.apk`.
Pacote `br.hexarcs.lnpocketdroid`, minSdk 24, Java 17.

Licença MIT.
