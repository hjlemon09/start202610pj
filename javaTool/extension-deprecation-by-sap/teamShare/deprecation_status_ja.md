# SAP「Deprecation Status」の理由・対応方針の日本語訳

## このツールで出来ること

SAP 公式の非推奨一覧「Deprecation Status」の各項目について、調査対象の extension 自身またはその依存先に含まれるか、現行環境で有効かどうかを CSV に一覧化します。extension ではない項目(API エンドポイント)は、調査対象の extension とは関係なく、別の CSV に 1 件ずつ一覧化します。どちらの CSV にも、一覧の英語の文言の右隣に日本語訳の列があります。この文書は、その日本語訳をまとめたものです。

| 英語の列 | 日本語訳の列 | 訳 |
|---|---|---|
| `Reason for deprecation`(非推奨の理由) | `Reason for deprecation (ja)` | R1〜R9 |
| `Mitigation plan`(対応方針) | `Mitigation plan (ja)` | M1〜M6 |

- `investigation_target_relative_path`、`investigation_target_absolute_path`(全調査対象をまとめた extension の CSV のみ): **調査対象の extension** のフォルダー。前者は SAP Commerce のホームフォルダー(`HYBRIS_HOME`)からの相対パス、後者は絶対パス。extension が見つからない場合は空
- `investigation_target_extension_status`(全調査対象をまとめた extension の CSV のみ): **調査対象の extension** の現行環境での状態。値の意味は下の `extension_status` と同じ
- `in_route`(extension の CSV のみ): 調査対象の extension 自身、またはその依存先に含まれるもの(影響があるもの)は `TRUE`、それ以外は `FALSE`
- `extension_status`(extension の CSV のみ): **`Deprecated Component`(非推奨となる extension)** の現行環境での状態。調査対象の extension の状態ではない。`ACTIVE (…)`(有効。括弧内は有効になった理由)、`INACTIVE`(無効。extension は存在する)、`NOT_FOUND`(extension が見つからない)、`UNKNOWN`(判断できない)
  - `ACTIVE (EXPLICIT)`: `localextensions.xml` で直接指定
  - `ACTIVE (AUTOLOAD)`: `<path autoload="true">` の検索範囲内で見つかった
  - `ACTIVE (PLATFORM)`: `bin/platform/ext` 配下の標準の自動ロード
  - `ACTIVE (DEPENDENCY)`: 有効な extension の `requires-extension` をたどって含まれた
- 対象: SAP Commerce Cloud 2211 の [Deprecation Status](https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/8bb15ed586691014a948d1553f4947cf.html?version=v2211)(2026-12-22 時点、112 件)
- SAP の公式訳ではなく、内容を伝えるための参考訳です。正確な内容は英語の原文で確認してください。
- 訳の列が `(未翻訳)` の行は、上記の時点より後に追加・変更された文言です。英語の列を確認してください。
- 訳の列が空の行は、英語の列も空です。

## 非推奨の理由(Reason for deprecation)

### R1. Accelerator UI・旧来の OCC テンプレート extension

- 対象: `acceleratorstorefrontcommons`、`yacceleratorstorefront`、`cmsoccaddon` など 81 件

> Accelerator UI と旧来の OCC テンプレート extension の非推奨化は、モダンでヘッドレスなコマース体験を提供するという SAP Commerce Cloud の方針に沿ったものです。

### R2. CAPTCHA

- 対象: `captchaaddon`

> Accelerator UI と旧来の OCC テンプレート extension の非推奨化は、モダンでヘッドレスなコマース体験を提供するという SAP Commerce Cloud の方針に沿ったものです。代替として、より柔軟で現実的な Web サイト保護の手段である CAPTCHA プラグインポイントが提供されています。詳細は SAP ドキュメント「CAPTCHA OCC APIs」「Implementing CAPTCHA Plug-In Point」を参照してください。

### R3. API エンドポイントの置き換え

- 対象: API エンドポイント 18 件(下の「API エンドポイントの置き換え先」参照)

> このエンドポイントは、改良された新しいエンドポイントに置き換えられました。

### R4. Event Tracking

- 対象: `eventtrackingmodel`、`eventtrackingpublisher`、`eventtrackingservices`、`eventtrackingwsaddon`

> Event Tracking モジュールは、古いライブラリを使った旧式の実装です。大量の顧客操作データを SAP Commerce Cloud のバックエンド経由で送る方式は、規模の拡大に対応できません。

### R5. hybrisanalyticsaddon

- 対象: `hybrisanalyticsaddon`

> hybrisanalyticsaddon は、Accelerator のイベントを取得して eventtrackingws AddOn に転送する古いモジュールです。大量の顧客操作データを SAP Commerce Cloud のバックエンド経由で送る方式は、規模の拡大に対応できません。

### R6. サポート終了の可能性

- 対象: `ldap`

> この extension は、今後サポートされなくなる可能性があります。

### R7. 旧プロモーション

- 対象: `promotions (legacy)`、`promotionsbackoffice (legacy)`

> 新しい Promotion Engine モジュールが、旧 Promotion モジュールと同等の機能を備え、さらに多くの改善も加えられているためです。

### R8. 旧バウチャー

- 対象: `voucher (legacy)`、`voucherbackoffice (legacy)`

> Promotion Engine モジュールの新しいクーポン機能が、旧 Voucher モジュールと同等の機能を備え、さらに多くの改善も加えられているためです。

### R9. 非推奨部分への依存

- 対象: `y2ysync`、`y2ysyncbackoffice`

> 製品の非推奨になった部分に依存しているためです。

## 対応方針(Mitigation plan)

### M1. Accelerator UI・旧来の OCC テンプレート extension

- 対象: R1・R2 と同じ 82 件

> Accelerator UI と旧来の OCC テンプレート extension の保守は、削除されるまで継続されます(削除日は現時点で未定)。ただし、よりモダンな代替手段への移行計画を始めることが推奨されています。移行の始め方は SAP ドキュメント「Changes to Planned Removal Date for Deprecated Accelerator UI and Extensions」「Deprecated AddOn-Based OCC V2 Extensions - Removal from SAP Commerce Cloud 2211 in 2027」を参照してください。

### M2. API エンドポイントの置き換え

- 対象: API エンドポイント 18 件。「○○」には置き換え先が入ります。

> 代わりに ○○ を使用してください。

### M3. Event Tracking

- 対象: R4 と同じ 4 件

> より拡張性の高い方式の一つは、ブラウザから該当エンドポイントへイベントを直接送ることです。例として、Intelligent Selling Services for SAP Commerce Cloud の Profile Tag(JavaScript)があります。Composable Storefront では、Event Tracking モジュールの extension が担っていた役割をイベントサービスが果たします。

### M4. hybrisanalyticsaddon

- 対象: `hybrisanalyticsaddon`

> より拡張性の高い方式の一つは、ブラウザから該当エンドポイントへイベントを直接送ることです。例として、Intelligent Selling Services の Profile Tag(JavaScript)があります。Spartacus では、Event Tracking モジュールの extension が担っていた役割をイベントサービスが果たします。

### M5. 旧プロモーション

- 対象: R7 と同じ 2 件

> 移行ガイドが製品ドキュメントで提供されています: 「Migrating to the Promotion Engine」

### M6. 旧バウチャー

- 対象: R8 と同じ 2 件

> 移行ガイドが製品ドキュメントで提供されています: 「Migrating Serial Vouchers to Multi-Code Coupons」「Migrating Promotional Voucher to Single-Code Coupon」

対応方針が書かれていないもの(空欄): `ldap`、`y2ysync`、`y2ysyncbackoffice`

## API エンドポイントの置き換え先

R3・M2 の対象です。API エンドポイントは extension ではないため、extension の CSV には含まれず、別の CSV に一覧化されます。実際に使用しているかどうかは、この CSV では判断できません。

| 非推奨 | 置き換え先 |
|---|---|
| `DELETE /{baseSiteId}/users/{userId}/carts/{cartId}/vouchers/{voucherId}` | `POST /{baseSiteId}/users/{userId}/carts/{cartId}/removeVoucher` |
| `POST /{baseSiteId}/users/{userId}/carts/{cartId}/vouchers` | `POST /{baseSiteId}/users/{userId}/carts/{cartId}/applyVoucher` |
| `PATCH /{baseSiteId}/users/{userId}/carts/{cartId}/save` | `PATCH /{baseSiteId}/users/{userId}/carts/{cartId}/savedCart` |
| `POST /{baseSiteId}/users/{userId}/carts/{cartId}/clonesavedcart` | `POST /{baseSiteId}/users/{userId}/carts/{cartId}/copySavedCart` |
| `PUT /{baseSiteId}/users/{userId}/carts/{cartId}/email` | `PUT /{baseSiteId}/users/{userId}/carts/{cartId}/setEmail` |
| `POST /{baseSiteId}/users/{userId}/customercoupons/{couponCode}/claim` | `POST /{baseSiteId}/users/{userId}/customercoupons/claim` |
| `DELETE /{baseSiteId}/users/{userId}/customercoupons/{couponCode}/claim` | `POST /{baseSiteId}/users/{userId}/customercoupons/discard` |
| `POST /{baseSiteId}/users/{userId}/customercoupons/{couponCode}/notification` | `POST /{baseSiteId}/users/{userId}/customercoupons/subscribeNotifications` |
| `DELETE /{baseSiteId}/users/{userId}/customercoupons/{couponCode}/notification` | `POST /{baseSiteId}/users/{userId}/customercoupons/unsubscribeNotifications` |
| `GET /{baseSiteId}/vouchers/{code}` | `POST /{baseSiteId}/vouchers/code/search` |
| `POST /{baseSiteId}/users/{userId}/mobilenumber` | `PUT /{baseSiteId}/users/{userId}/mobilenumber` |
| `DELETE /{baseSiteId}/users/{userId}/mobilenumber` | `PUT /{baseSiteId}/users/{userId}/mobilenumber` |
| `POST /{baseSiteId}/users/{userId}/mobilenumber/verificationcode` | `POST /{baseSiteId}/users/{userId}/mobilenumber/sendVerificationCode` |
| `PUT /{baseSiteId}/users/{userId}/login` | `POST /{baseSiteId}/users/{userId}/login` |
| `PUT /{baseSiteId}/users/{userId}/password` | `POST /{baseSiteId}/users/{userId}/password` |
| `POST /{baseSiteId}/forgottenpasswordtokens` | `POST /{baseSiteId}/passwordRestoreToken` |
| `GET /assistedservicewebservices/customers/autocomplete` | `POST /assistedservicewebservices/customers/suggestions/search` |
| `GET /assistedservicewebservices/customers/search` | `POST /assistedservicewebservices/customers/search` |
