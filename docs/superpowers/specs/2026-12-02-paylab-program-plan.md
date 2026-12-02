# PayLab + PayLab Ops Assistant — Nihai Program Planı

Tarih: 2026-12-02 · Durum: **Onay bekliyor** · Kaynaklar: `paylab-build-prompt.md`, `paylab-ops-assistant-build-prompt.md`

---

## 0. Karar özeti

| Konu | Karar |
|---|---|
| Repo yapısı | İki ayrı GitHub reposu: `paylab` ve `paylab-ops-assistant`. Ortak kod yok, yalnızca **sürümlü sözleşmeler** paylaşılır. |
| Paket kökü | `com.ssay.paylab.<service>` (PayLab) · `com.ssay.paylab.ops` (Assistant) — tutarlılık için PayLab da `com.ssay` altına alındı. |
| Yerel klasörler | `D:/repo/projects/paylab` (yeni `git init`) · `D:/repo/projects/paylab-ops-assistant` (yeni `git init`). Üst klasördeki mevcut repoya dokunulmaz. |
| Bağımlılık yönü | Assistant, PayLab'ı **okur** (doküman, GET API, read-only view, Prometheus). PayLab, Assistant'ı yalnızca konsoldaki istemci olarak kullanır; Assistant yoksa PayLab tek başına çalışır (feature flag). |
| Assistant → PayLab giriş kapısı | `admin-bff` üzerindeki GET-only `/api/ops/**` + PostgreSQL read-only rolü (`paylab_ops_ro`) ile `ops` view'ları + Prometheus. Başka yol yok. |
| SSE / Report şeması sahibi | **Assistant reposu** (brief §7b). PayLab konsolu bunu sabit bir sürümde vendor'lar. |
| Doküman sahibi | **PayLab reposu** (runbook, ADR, OpenAPI, event şemaları). Assistant, PayLab'ı sabit bir commit SHA'da ingest eder. |

---

## 1. Repo sınırları ve sözleşmeler

```
                 ┌──────────────────────── paylab (GitHub) ─────────────────────────┐
 operator ──►  admin-console (Angular) ──► admin-bff ──► payment/ledger/payout/recon/...
                                              │  ▲
                 /api/investigations/** proxy │  │ /api/ops/** (GET-only, client-credentials)
                 /api/evidence/**  proxy      ▼  │
                 ┌──────────────── paylab-ops-assistant (GitHub) ───────────────────┐
                 │  /investigations, /events (SSE), /evidence                        │
                 │  tools ──► admin-bff /api/ops/**  ·  PG views (paylab_ops_ro)      │
                 │        ──► Prometheus (metric allowlist)                          │
                 │  ingestion ──► paylab repo @ pinned SHA (docs/, openapi, schemas) │
                 └───────────────────────────────────────────────────────────────────┘
```

| # | Sözleşme | Sahibi | Tüketen | Taşıma şekli | Kırılma koruması |
|---|---|---|---|---|---|
| C1 | Doküman korpusu: `docs/runbooks`, `docs/adr`, README, posting-template tablosu, discrepancy tanımları, postmortem'ler | PayLab | Assistant ingestion | Git checkout @ SHA (`PAYLAB_DOCS_REF`) | Runbook front-matter şeması PayLab CI'da lint edilir |
| C2 | OpenAPI spec'leri (`/api/ops/**` dahil) | PayLab | Assistant tools + ingestion | PayLab release asset `paylab-ops-surface-<ver>.zip` | PayLab'da OpenAPI diff testi; Assistant'ta WireMock stub'ları spec'ten üretilir |
| C3 | Event JSON Schema'ları | PayLab `contracts` | PayLab consumer'ları + Assistant ingestion | Aynı release asset | PayLab contract testleri |
| C4 | `ops` view'ları + `paylab_ops_ro` rolü (her servis DB'sinde) | PayLab (Flyway) | Assistant query catalog | DB bağlantısı (compose ortak ağ) | PayLab'da view sözleşme testi (kolon adı/tipi snapshot) |
| C5 | Metrik kataloğu (ad, label, anlam) + alert adları | PayLab | Assistant `queryMetric` allowlist, runbook eşleme | `docs/observability/metrics.md` (C1 içinde) | Prometheus kural testleri + katalog/kod tutarlılık testi |
| C6 | Chaos / senaryo API'si (profil `chaos`, varsayılan kapalı) | PayLab | Assistant senaryo harness'i (Phase 6) | REST, OpenAPI C2 içinde | Yalnızca `chaos` profilinde ayağa kalkar; ArchUnit + test |
| C7 | SSE event şeması + `InvestigationReport` şeması + kayıtlı SSE akışları | Assistant | PayLab konsolu (13b) | Assistant release asset `ops-contracts-<ver>.zip` → `paylab/admin-console/src/testing/ops-contracts/v1/` | Konsol testleri fixture'ları şemaya göre doğrular; `scripts/sync-ops-contracts` sürüm pinler |
| C8 | Proposed action tipleri → konsol ekranı eşlemesi | Assistant (tipler) / PayLab (route'lar) | Konsol | C7 içindeki enum | Bilinmeyen tip = bağlantısız metin; konsol testi tüm enum değerlerini kapsar |

**Kimlik doğrulama**
- Konsol → `admin-bff`: Keycloak OIDC, roller `ops-viewer`, `ops-admin`.
- `admin-bff` → Assistant: Assistant API anahtarı (env, yalnızca BFF'de).
- Assistant → `admin-bff /api/ops/**`: Keycloak client-credentials, client `ops-assistant`, rol `ops-readonly`. Bu rol yalnızca GET'e izin verir (BFF'de method + path allowlist, testli).
- Assistant → PG: `paylab_ops_ro` — yalnızca `ops` şemasındaki view'larda `SELECT`, `statement_timeout`, `default_transaction_read_only=on`.
- Vault hiçbir koşulda ops ağında değildir.

---

## 2. PayLab tasarımı (önceki turdan, onaylanacak hâli)

### 2.1 Kapsam
1. Çok satıcılı sepet; satıcı bazında bölme; satır bazında kısmi iade.
2. Açık geçiş tablolu durum makinesi, optimistic lock, tipli hata + RFC 7807.
3. `Money(long, Currency)`; largest-remainder ile deterministik bölme.
4. Taksit: BIN + banka + kampanya fiyat tablosu; fark müşteride / işyerinde; upfront / per-installment settlement.
5. Simüle 3DS ve iki banka simülatörü; `liabilityShift` chargeback sorumluluğunu belirler.
6. Sağlık bazlı routing + failover; sonucu belirsiz provizyon asla tekrarlanmaz → `AUTH_UNKNOWN` + sorgu.
7. Vault: envelope encryption, kesintisiz anahtar rotasyonu, HMAC parmak izi; PAN taraması build'i kırar.
8. Append-only defter (DB trigger), türetilmiş bakiyeler, invariant checker.
9. Payout (hold, negatif bakiye netleştirme, banka callback'leri), chargeback (reserve, representment), Spring Batch ile üç yönlü mutabakat.
10. Outbox, Kafka retry/DLT, sürümlü şemalar, webhook'lar, gözlemlenebilirlik, k6, defter kanıt betiği; F1–F12 testleri.
11. Konsol + Investigations modülü (Assistant istemcisi).

### 2.2 Düzen
```
paylab/
├─ pom.xml (parent + BOM)
├─ platform/  paylab-money · paylab-contracts · paylab-outbox · paylab-messaging
│             paylab-web · paylab-test-support · paylab-arch-rules
├─ services/  payment · vault · acquirer-sim · ledger · payout · recon · notification · admin-bff
├─ admin-console/
├─ infra/     compose/ · prometheus/ · alertmanager/ · grafana/ · otel/ · keycloak/
├─ perf/      k6/ · ledger-proof.sql
├─ scripts/   e2e-smoke · sync-ops-contracts · release-ops-surface
└─ docs/      adr/ · runbooks/ · observability/ · perf/ · superpowers/specs/
```
Servis paketleri: `controller · dto · mapper · service · service.impl · domain · persistence · integration · messaging · config · exception`. `domain` Spring/JPA'sız; servisler birbirinin paketini import edemez (ArchUnit).

Veritabanı: tek PG16 sunucusunda servis başına DB + kullanıcı; **vault ayrı PG container + ayrı ağ**. Her DB'de ayrıca `ops` şeması + `paylab_ops_ro` rolü (C4).

Compose ağları: `paylab-internal` (her şey), `paylab-vault` (payment ↔ vault), `paylab-ops` (admin-bff, PG ops rolü, Prometheus — Assistant compose'u bu ağa `external` olarak bağlanır).

### 2.3 Kayıt şablonları (Dr +, Cr −, her kayıt Σ = 0)
Eklenen hesaplar: `acquirer_fee_expense`, `installment_fee_expense`, `chargeback_receivable:{acq}`.

Örnek: L1 S1 600,00 (%8 → 48,00) · L2 S2 300,00 (%15 → 45,00) · L3 S3 100,00 (%10 → 10,00) · 3 taksit, müşteri farkı %3 → 30,00 · toplam 1.030,00.

| Olay | Dr | Cr |
|---|---|---|
| Capture | customer_funds_in_transit 1030,00 | seller_payable:S1 552,00 · S2 255,00 · S3 90,00 · platform_commission_revenue 103,00 · installment_fee_revenue 30,00 |
| Clearing (per-installment) | acquirer_receivable:acq-a [vd T+30] 343,34 · [T+60] 343,33 · [T+90] 343,33 | customer_funds_in_transit 1030,00 |
| Clearing (upfront) | acquirer_receivable:acq-a [vd T+N] 1030,00 | customer_funds_in_transit 1030,00 |
| Taksit settlement | bank_cash 337,16 · acquirer_fee_expense 6,18 (+ installment_fee_expense, fark işyerindeyse) | acquirer_receivable:acq-a 343,34 |
| Satır iadesi (L2, 150,00) | seller_payable:S2 127,50 · platform_commission_revenue 22,50 · installment_fee_revenue 4,50 | refunds_payable 154,50 |
| ↳ banka iadeyi düşer | refunds_payable 154,50 | acquirer_receivable:acq-a 154,50 |
| Payout talimatı | seller_payable:S1 552,00 | payout_clearing 552,00 |
| ↳ başarılı / reddedildi / sonradan iade | payout_clearing / payout_clearing / bank_cash | bank_cash / seller_payable:S1 / seller_payable:S1 |
| Chargeback açılış (L1 618,00, sorumlu satıcı) | chargeback_receivable:acq-a 618 · seller_payable:S1 552 · platform_commission_revenue 48 · installment_fee_revenue 18 | acquirer_receivable:acq-a 618 · chargeback_reserve 618 |
| ↳ sorumlu banka (3DS fraud, F10) | chargeback_receivable:acq-a 618 | acquirer_receivable:acq-a 618 — satıcıya dokunulmaz, otomatik itiraz |
| Kazanıldı | acquirer_receivable 618 (+ karşılık varsa chargeback_reserve 618) | chargeback_receivable 618 (+ S1 552 · komisyon 48 · fark 18 geri) |
| Kaybedildi (satıcı) | chargeback_reserve 618 | chargeback_receivable 618 |
| Kaybedildi (platform/banka) | chargeback_loss 618 | chargeback_receivable 618 |

İade yuvarlaması kümülatiftir: `alloc(Σiade_k) − alloc(Σiade_{k−1})`; satır tamamen iade edilince komisyon iadesi orijinale kuruşu kuruşuna eşit olur (property test).

### 2.4 Onaylanacak varsayılanlar (PayLab iş kuralları)
1. Ayrı repolar, yukarıdaki klasörler.
2. Müşterinin ödediği taksit farkı platform geliri, satıcıyla paylaşılmaz.
3. İşyerinin ödediği fark platform gideri, satıcıya yansıtılmaz.
4. Kısmi iadede taksit farkı iadeyle orantılı iade edilir.
5. Per-installment modelde iade, bir sonraki settlement'tan tek seferde düşülür (diğer model sınırlama olarak yazılır).
6. Satıcıya ödeme: capture + risk seviyesine göre bekleme (LOW 3 / MED 7 / HIGH 14 gün) **ve** bankanın değer tarihi geçmiş olmalı; per-installment'ta pay taksit taksit açılır.
7. Chargeback'te sorumlu satıcı yalnızca net payıyla borçlanır; komisyonu platform iade eder; chargeback ücreti yok.
8. Sorumluluk matrisi: fraud + 3DS authenticated/attempted → banka; fraud, 3DS yok → satıcı (korumalı satıcıda platform); teslim edilmedi → satıcı (kanıt varsa itiraz); mükerrer → satıcı.
9. Provizyondan sonra otomatik capture; API ayrı capture/void'i destekler.
10. Yalnızca TRY; KDV kapsam dışı (sınırlama).
11. Konsol kimlik doğrulaması Keycloak ile (yeni bağımlılık; standart OIDC + rol eşleme).
12. Performans sayıları bu Windows + Docker Desktop makinesinde ölçülür; donanım ve SHA kayda geçer.
13. Konsol görünümü: koyu "ops terminali", hareketli para akışı (Sankey), canlı olay akışı, circuit breaker nabzı — Phase 13'te ui-ux-pro-max ile taslak gösterilip onaylatılır.

---

## 3. Assistant brief'inin PayLab'a getirdiği ek işler

| Ek iş | Neden (Assistant brief) | PayLab fazı |
|---|---|---|
| `admin-bff` servisi: konsol backend'i, Keycloak rolleri, append-only audit log, `/api/ops/**` GET-only yüzey, `/api/investigations/**` + `/api/evidence/**` proxy (SSE `SseEmitter`, `Last-Event-ID` geçirme) | §5 tools, §7b client security | 0 (iskelet) · 11 (ops yüzeyi) · 13 (konsol) · 13b (proxy) |
| `ops` view'ları + `paylab_ops_ro` rolü; her tablo ilgili fazda eklenince view'ı da eklenir | §1.1 read-only DB role, §1.2 query catalog | 5 ledger · 7 payout · 8 chargeback · 9 recon · 4 outbox/DLT |
| `/api/ops/**` uç noktaları: `payments/{id}`, `payments/{id}/timeline`, `payout-batches/{id}`, `chargebacks/{id}`, `dlt/summary` | §5 tool tablosu | 11 |
| Chaos/senaryo API (`chaos` profili): banka gecikme/timeout/decline/reset, settlement dosyası mutasyonları (duplicate, 1 kuruş, geç, value-date), poison mesaj enjekte, webhook endpoint kapatma, burst tetikleme | §8.1 deterministik senaryolar | 3 · 4 · 9 · 10 (her biri kendi hook'unu getirir) · 12'de toplanır |
| Konsolda 4 audited akış: `RERUN_RECONCILIATION`, `REPLAY_DLT`, `HOLD_SELLER_PAYOUT`, `STATUS_INQUIRY` | §5 proposed actions | 9 · 4/10 · 7 · 3 (backend) · 13 (ekran) |
| Runbook'lar front-matter'lı (`id`, `alert`, `services`, `tags`, `dashboards`) ve sabit başlık hiyerarşili; alert adı = Prometheus alert adı. **Runbook yazımı Phase 11'e çekilir** (14'te cilalanır), çünkü Assistant Phase 1'den itibaren korpusa ihtiyaç duyar | §4.1–4.2 | 11 · 14 |
| Metrik kataloğu `docs/observability/metrics.md` | §5 `queryMetric` allowlist | 11 |
| Incident kaydı: Alertmanager webhook → `admin-bff` `incidents` (firing/resolved zaman çizelgesi + operatör notları), `/api/ops/incidents/{id}` | §6 postmortem mode (`INC-7`) | 11 |
| Postmortem'ler `docs/postmortems/` (senaryo çalışmalarından) | §4.1 korpus | 12 · 14 |
| Release asset `paylab-ops-surface-<ver>.zip` (OpenAPI, event şemaları, view sözleşmesi, metrik kataloğu) | C2–C5 | 11'de ilk sürüm, sonra her değişiklikte |

---

## 4. Ortak takvim (kritik yol)

Her satır bir onay noktasıdır; her fazın sonunda build + tüm testler + özet + riskler + **DUR**.

| Sıra | PayLab | Assistant | Bağımlılık notu |
|---|---|---|---|
| 1 | P0 iskelet (+ `admin-bff` iskeleti, `paylab-ops` ağı) | — | |
| 2 | P1 payment core (F2) | — | |
| 3 | P2 vault (F11, PAN taraması) | — | |
| 4 | P3 acquirer-sim, routing, `AUTH_UNKNOWN` (F1, F6) + banka chaos hook'ları | — | |
| 5 | P4 outbox/Kafka/DLT (F3–F5) + DLT replay + poison hook | — | |
| 6 | P5 ledger + `ops` view'ları (defter kanıtı) | — | |
| 7 | P6 taksit + iade + komisyon | **A0** iskelet, compose (pgvector + Ollama) | A0 PayLab'a bağlı değil |
| 8 | P7 payout (F9) + hold akışı | **A1** ingestion (PayLab @ SHA) | ADR'ler + ilk runbook'lar yeterli |
| 9 | P8 chargeback (F10) | **A2** hibrit arama + RRF | |
| 10 | P9 recon (F7, F8) + rerun + dosya chaos hook'ları | **A3** guardrail'ler | |
| 11 | P10 webhook (F12) + endpoint-down hook | — | |
| 12 | P11 gözlemlenebilirlik + **tüm runbook'lar** + metrik kataloğu + incident kaydı + `/api/ops/**` + ilk `paylab-ops-surface` release | — | Assistant A4'ün ön koşulu |
| 13 | — | **A4** tool katmanı + query catalog (C4 view'larına karşı) | |
| 14 | P12 k6 lab + ledger proof + postmortem'ler | **A5** investigation akışı + SSE + **kayıtlı akış release'i** (C7) | 12 ve A5 paralel olabilir |
| 15 | P13 Angular konsol (ui-ux-pro-max) | **A6** senaryo harness'i (chaos API ile 40+ senaryo) | A6 PayLab compose'u ister |
| 16 | P13b Investigations modülü + BFF proxy (C7 fixture'larıyla) | **A7** eval runner + CI gate + model karşılaştırma | 13b, A5 release'ini ister |
| 17 | — | **A8** postmortem modu · **A9** gözlemlenebilirlik | |
| 18 | P14 README, ADR, runbook cilası; 13b'yi **canlı** Assistant'a karşı doğrulama | **A10** README, ADR, örnek raporlar | İki README birbirine sürüm/SHA ile bağlanır |

Çalışma düzeni: PayLab bu oturumda/klasörde yürür. Assistant'a geçildiğinde onun için **ayrı bir oturum** (kendi klasöründe) açmayı öneririm; böylece iki repo ve geçmişleri karışmaz. Sözleşme değişiklikleri yalnızca release asset'leri üzerinden akar.

---

## 5. Kalan açık sorular (varsayılan önerili)

1. **SSE / Report şeması sahibi** → Assistant reposu (önceki "PayLab tanımlasın" önerimi geri çekildi; brief §7b bunu Assistant'a veriyor).
2. **Evidence görüntüleme** → Konsol `doc:` ve `tool:` rozetlerini BFF üzerinden Assistant'ın `GET /evidence/{id}` ucuyla açar. PayLab'da ayrı `/api/docs` gerekmez.
3. **Assistant'ın PayLab'a REST erişimi** → yalnızca `admin-bff /api/ops/**` üzerinden (servislere doğrudan değil); tek giriş, tek audit noktası.
4. **Incident kaynağı** (`INC-7`) → PayLab'da Alertmanager webhook'u ile beslenen minimal incident kaydı. Alternatif: incident'leri yalnızca Assistant'ın senaryo harness'i üretir (daha az PayLab işi, ama gerçek alarmlarla bağlantı kopar).
5. **Korpus ingest kaynağı** → PayLab reposunun belirli bir commit SHA'sı (yerelde klasör, CI'da `git clone --depth 1` @ ref). Release zip'inden ingest de mümkün ama SHA metadata'sı brief §4.2'de istendiği için git tercih edildi.
6. **Hosted model profili** (Assistant §2) → Anthropic Claude (Spring AI Anthropic). Eval karşılaştırması: Ollama (yerel) vs Claude. API anahtarı yalnızca manuel live-eval workflow'unda secret olarak kullanılır.
7. **Ollama modelleri** → sohbet `qwen2.5:7b-instruct`, embedding `nomic-embed-text` (bu makinede GPU durumuna göre A0'da teyit edilir).
8. **GitHub** → iki repo da senin hesabında public; push ve repo oluşturma her seferinde senin onayınla.
9. **Phase 13b zamanlaması** → A5 release'i hazır değilse PayLab P13'ten P14'e geçilir, 13b A5 sonrasında yapılır; README'de doğrulama tarihi/sürümü yazılır.

Ek olarak §2.4'teki 13 PayLab varsayılanı.

---

## 6. Riskler

| Risk | Etki | Önlem |
|---|---|---|
| View sözleşmesi PayLab'da değişip Assistant query catalog'unu kırar | Assistant tool'ları sessizce yanlış döner | C4 kolon snapshot testi + `paylab-ops-surface` sürümü; Assistant fixture'ları sürüme pinli |
| Runbook'lar geç yazılırsa Assistant retrieval eval'i anlamsız olur | A2/A7 gecikir | Runbook yazımı P11'e çekildi; her alert kuralı runbook'suz merge edilemez (CI kontrolü) |
| Windows + Docker Desktop'ta k6 ve Ollama aynı anda kaynak çeker | Ölçümler gürültülü | k6 koşuları Assistant kapalıyken; sonuç dosyasına donanım yazılır |
| Chaos API'nin yanlışlıkla prod profilinde açık kalması | Güvenlik | Yalnızca `chaos` profili + ArchUnit + başlangıçta açık uyarı log'u + test |
| Yerel LLM'in yapılandırılmış çıktıda kararsızlığı | A5/A7 kırılgan | CI tamamen record/replay; live eval ayrı ve manuel |
| İki repo arasında sürüm kayması | Konsol fixture'ları gerçek akıştan sapar | `sync-ops-contracts` tek kaynak; P14'te canlı doğrulama |
