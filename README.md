# LN Pocket Droid

LN Pocket nativo em Java (Android), **só phoenixd**. Mesmo recorte do
[ln-pocket](https://github.com/Hexarcs/ln-pocket) Python — gerar invoice no
nó e expor por API — sem Python/proot pro servidor. O proot só continua
necessário pro **phoenixd** rodar no celular; este app acha ele em
`127.0.0.1:9740` (mesma rede local do aparelho).

Sem usuários, sem banco, sem frontend web: estado em memória, foreground
service com notificação, zero dependências. Testado em aparelho real
(2026-12-22): Pocket POS gerou invoice pelo app.

Arquitetura: **phoenixd** (nó, Termux/proot) → **LN Pocket Droid** (este
app, API porta 5000) → **KIX Pocket POS / KIX Print POS** (cobrança).
Sem LNbits, sem servidor externo.

## Rodar o phoenixd no Termux (proot Debian)

### Pré-requisitos

- Termux — **recomendável baixar do F-Droid**; a versão da loja
  (Play Store) funciona em alguns celulares, mas é antiga e sem manutenção.
- Wake-lock: rode `termux-wake-lock` numa sessão do Termux (fora do
  proot) sempre que o caixa for operar, senão o Android pode matar as
  sessões com a tela apagada. `termux-wake-unlock` libera ao fechar.
- Seed de 12 palavras (existente ou nova) — **nunca cole em chat/print**.

### 1. Instalar proot Debian e phoenixd

```bash
pkg install proot-distro
proot-distro install debian
proot-distro login debian
apt update && apt install -y wget unzip curl
cd ~
wget https://github.com/ACINQ/phoenixd/releases/download/v0.9.5/phoenixd-0.9.5-linux-arm64.zip
unzip -j phoenixd-0.9.5-linux-arm64.zip
chmod +x phoenixd phoenix-cli
```

### 2. Seed existente

```bash
mkdir -p ~/.phoenix
printf 'Digite as 12 palavras: '
read -rs SEED; echo
printf '%s\n' "$SEED" > ~/.phoenix/seed.dat
chmod 600 ~/.phoenix/seed.dat
unset SEED
./phoenixd --agree-to-terms-of-service
```

`read -rs` não mostra as palavras. **Nenhuma outra instância** com a
mesma seed pode rodar ao mesmo tempo (Phoenix mobile ou outro
phoenixd): seed compartilhada causa falha e pode dar force-close.
Sucesso = log `connected to lightning peer` + `listening on
http://0.0.0.0:9740`. Deixe a sessão rodando.

### 3. Sem seed: carteira nova

Pule o `read -rs` e suba direto; na primeira vez o phoenixd gera a
seed em `~/.phoenix/seed.dat`:

```bash
mkdir -p ~/.phoenix
./phoenixd --agree-to-terms-of-service
```

Backup: pare (Ctrl+C), `cat ~/.phoenix/seed.dat` só você, anote em
papel. Carteira nova começa sem canal: primeiros recebimentos abrem o
canal com a ACINQ e a taxa de liquidez é descontada deles (o primeiro
valor pode vir menor, ou só virar canal). Depois, receber dentro da
capacidade inbound é sem essa taxa.

### 4. Religar depois de fechar Termux/reiniciar

Seed não se digita de novo; fica em `~/.phoenix/seed.dat` e o
`~/.phoenix/phoenix.conf` guarda as senhas geradas.

```bash
termux-wake-lock          # fora do proot
proot-distro login debian
~/phoenixd                # esperar listening 9740, deixar rodando
```

## Configurar o LN Pocket Droid

O botão **Help** do app traz 3 botões que copiam os comandos prontos
para colar no Termux: (1) instalar o proot Debian, (2) instalar o
phoenixd dentro do Debian e (3) mostrar só a senha limited
(`grep '^http-password-limited-access=' ~/.phoenix/phoenix.conf`,
sem expor a senha full na tela).

1. Abra o app e preencha:
   - **URL do phoenixd**: `http://127.0.0.1:9740` (padrão)
   - **Senha LIMITED**: `http-password-limited-access` do
     `~/.phoenix/phoenix.conf` no proot. **Nunca a senha full** — a
     limited só cria invoice e consulta pagamento, não move fundos.
   - **API key**: você inventa uma forte (ex.: `openssl rand -hex 24`
     no proot). É a mesma chave que vai no POS.
2. Toque **Iniciar servidor**. Escuta na porta **5000**.
3. No POS: URL `http://IP-DESTE-CELULAR:5000` + API key. No mesmo
   aparelho, `http://127.0.0.1:5000` também funciona.

> Se o LN Pocket Python estiver rodando no proot, pare ele antes
> (Ctrl+C no `python3 app.py`): os dois escutam na 5000 e o POS pode
> falar com o Python, dando falso positivo no teste. Usando a mesma
> API key do `.env`, o POS não muda nada.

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

Só recebe: `out=true` recusado com 400. Chave errada: 401. Erro no
nó: 502.

## Segurança

- Só a senha **limited** entra no app. A full só sai do
  `phoenix.conf` pra máquina-cofre (ex.: LNbits em outra máquina),
  nunca fica no celular do caixa nem em chat/print/Git.
- Nunca exponha 5000 nem 9740 direto na internet. Rede local ou
  Tailscale, API key forte.
- Config em SharedPreferences simples (como no Pocket POS): trate o
  aparelho do caixa como aparelho do caixa.
- Desative a otimização de bateria pro app e pro Termux.

## Build

```bash
./gradlew assembleDebug
```

APK em `app/build/outputs/apk/debug/app-debug.apk`.
Pacote `br.hexarcs.lnpocketdroid`, minSdk 24, Java 17, zero
dependências.

Licença MIT — veja [LICENSE](LICENSE).
