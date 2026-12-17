# OCC API関連のエクステンション・リソースかどうかを判断する方法

## ドキュメント情報

- 作成日：2026-12-16
- 対象バージョン：SAP Commerce Cloud **2211-jdk21**。根拠は2211の公式ドキュメントを基準に調査した。2211のドキュメントで見つからなかった内容は、2205のドキュメント（[O5] [O10] [O15]）で補った。2211-jdk21専用のドキュメントで個別に確認したものではない。
- 目的：プロジェクトにあるエクステンションが**OCC（RESTウェブサービス）用かどうかをまず区別**し、その次に**必要かどうかを検討**できるようにする。
- 対象：SAP公式ドキュメントに載っているエクステンションはもちろん、**公式ドキュメントに載っていないエクステンション**（どういう経緯で入ったか分からないが、今あるもの）も含む。
- 範囲：ソースフォルダと設定ファイルを見て静的に判断する方法。サーバーを起動して実際にAPIを呼び出して確認する方法は扱わない。
- 入力資料：
  - エクステンションの有効化・依存関係の調査結果（`localextensions.xml`、`extensioninfo.xml`）：`extension-activation.csv`、`dependencies.csv`、`reverse-dependencies.csv`
    - 開発環境の格納場所：（ここに記入）
  - エクステンション内のファイルの調査結果：`resource-files.csv`
    - 開発環境の格納場所：（ここに記入）
- 根拠の表示：SAP公式ドキュメントに書かれている内容には出典番号（[O1]など）を付ける。公式ドキュメントの規則や例からこのドキュメントが導いた判断には、**「このドキュメントの判断」**と書く。
- deprecatedの表示：deprecatedになったAddOn方式のOCCを扱う公式ドキュメント（[O2 (deprecated)][o2]、[O3 (deprecated)][o3]、[O4 (deprecated)][o4]、[O16 (deprecated)][o16]）は、参照するたびに番号の横に`(deprecated)`を付ける。

---

## 1. 結論

### 1-1. 判断カテゴリ（分類ラベル）

| ラベル | 意味 | 確実度 |
|---|---|---|
| `OCC_OFFICIAL` | 公式ドキュメントにOCCエクステンションまたはOCC AddOnとして載っている | 確定 |
| `OCC_STRUCTURE` | 公式ドキュメントにこのエクステンションの説明はないが、OCCエクステンションまたはOCC AddOnの構造規則に合う | 確定 |
| `OCC_RELATED` | 構造規則には合わないが、OCCモジュールに依存しているか、OCC専用の要素を使っている | 可能性（人が確認） |
| `NOT_OCC` | 上のどれにも当てはまらない | この方法ではOCC関連の根拠がない |
| `UNDETERMINED` | エクステンションのファイル一覧を確認できず、依存関係にも手がかりがない | 判断不可（ファイル一覧を作ってから再判断） |

`OCC_RELATED`と`NOT_OCC`には、静的判断の限界がある（7.）。

### 1-2. 判断の流れ

上から順に確認し、最初に当てはまった項目のラベルに決める。ラベルが決まった後も残りの項目を確認し、当てはまるものを根拠として一緒に残す。

```text
1-2-1. 2.の表にある ------------------------------------------ はい --> OCC_OFFICIAL
  | いいえ
  v
1-2-2. 名前がoccで終わり、web-spring.xmlがある --------------- はい --> OCC_STRUCTURE
  | いいえ
  v
1-2-3. OCCウェブサービスに入っているAddOnである -------------- はい --> OCC_STRUCTURE
  | いいえ
  v
1-2-4. 1-2-2.の条件が片方だけ合う ---------------------------- はい --> OCC_RELATED
  | いいえ
  v
1-2-5. OCCモジュール依存 / OCCだけが要求 / addonsrcのコピー -- はい --> OCC_RELATED
  | いいえ
  v
1-2-6. OCC専用の要素がある ----------------------------------- はい --> OCC_RELATED
  | いいえ
  v
1-2-7. ファイル一覧を確認できなかった ------------------------ はい --> UNDETERMINED
  | いいえ
  v
1-2-8. NOT_OCC
```

- 1-2-1. 2.の表（公式ドキュメントにOCC用として載っているエクステンション）にある → `OCC_OFFICIAL`（2.）
- 1-2-2. 名前が`occ`で終わり、`resources/occ/v2/<名前>/web/spring/*-web-spring.xml`がある → `OCC_STRUCTURE`（3-1.）
- 1-2-3. `acceleratoraddon`フォルダがあり、OCCウェブサービスエクステンションの`extensioninfo.xml`に`requires-extension`として入っているAddOnである → `OCC_STRUCTURE`（3-2.）
- 1-2-4. 1-2-2.の2つの条件のうち片方だけ合う → `OCC_RELATED`（3-1.）
- 1-2-5. `commercewebservices`または`commercewebservicescommons`に依存している、OCCエクステンションだけがこのエクステンションを要求している、または`web/addonsrc/<OCC AddOn名>/`がある → `OCC_RELATED`（3-3.）
- 1-2-6. `@WsDTOMapping`、`AbstractCustomMapper`、`fieldMapper`などOCC専用の要素がある → `OCC_RELATED`（3-4.、5.）
- 1-2-7. 上のどれにも当てはまらず、エクステンションのファイル一覧を確認できなかった → `UNDETERMINED`
- 1-2-8. 上のどれにも当てはまらない → `NOT_OCC`

分類が終わったら、エクステンションごとにラベルと根拠に6.の情報を付けて、要否の検討に渡す。

---

## 2. 公式ドキュメントに載っているエクステンション

次の表のエクステンションは`OCC_OFFICIAL`に分類する。根拠列のドキュメントが、そのエクステンションをOCCエクステンション、OCC AddOn、またはそのテンプレートとして説明している。

| エクステンション | 役割 | deprecated | 根拠 |
|---|---|---|---|
| `commercewebservices` | Commerce Facadeの一部をRESTウェブサービスとして公開する。Spring MVCベース。商品・ユーザー・カート・注文など共通コマース機能のOCCサーバーで、OCCエクステンションはこのエクステンションに依存してそのウェブコンテキストに統合される | | [O1] [O8] [O9] |
| `commercewebservicescommons` | ウェブサービスのキャッシュ制御、データマッピング、エラー定義。OCCで公開するDTOのBean定義と、ModelとDTOの間のマッパーがこのエクステンションにある | | [O3 (deprecated)][o3] [O8] |
| `yocc` | OCCエクステンションを作るテンプレート。作ったエクステンションは名前が`occ`で終わる必要があり、`commercewebservices`に依存する | | [O1] [O15] |
| `cmsocc` | CMSのページ・コンポーネントをOCCで取得する。`cmsfacades`（CMSのロジック）、`cmswebservices`（CMS関連のREST層）とは別のエクステンションである | | [O10] [O11] |
| `b2bocc` | B2B機能をOCCで公開する | | [O8] |
| `acceleratorocc` | Core Acceleratorの機能をOCCで公開する。2211 APIドキュメントのSOP決済とmerchant callbackの説明がこのエクステンションにつながる | | [O12] [O13] |
| `customerticketingocc` | 問い合わせ（Customer Service）機能のOCC。Composable StorefrontのCustomer Service機能を使うには必要である | | [O14] |
| `ycommercewebservices`、`ycommercewebservicestest` | AddOn方式のOCCのテンプレートエクステンションと、そのテストエクステンション | ✓ | [O2 (deprecated)][o2] [O3 (deprecated)][o3] [O8] [O16 (deprecated)][o16] |
| `yoccaddon` | OCC AddOnを作るテンプレート | ✓ | [O4 (deprecated)][o4] |
| `acceleratorwebservicesaddon`、`cmsoccaddon`、`b2boccaddon`、`consignmenttrackingoccaddon`、`savedorderformsoccaddon`、`occ-addon-converter` | 削除予定のOCC AddOnと関連エクステンション | ✓ | [O2 (deprecated)][o2] [O8] [O16 (deprecated)][o16] |

- deprecated：AddOn方式のOCC v2は2205からdeprecatedで、削除スケジュールが発表されている。SAPはextension方式での実装を推奨している。[O2 (deprecated)][o2] [O16 (deprecated)][o16]
- `cmsocc`と`yocc`の個別ページ（[O10] [O15]）は2205のドキュメントである。`cmsocc`の2211での役割は[O11]で確認した。
- `webservicescommons`（Web Services Commonsモジュール）はこの表に入れない。OCC専用かどうかは公式ドキュメントで確認できなかった（3-3.）。
- 上の表は、今回の調査で公式ドキュメントにより確認したエクステンションのすべてである。表にないエクステンションは3.の規則で判断する。

---

## 3. 公式ドキュメントに載っていないエクステンション

2.の表にないエクステンションは、次の順に判断する。当てはまる段階が出てきたら、その段階のラベルに決める。ラベルが決まった後も残りの段階を確認し、当てはまるものを根拠として一緒に残す（6.）。

| 段階 | 当てはまれば | 当てはまらなければ |
|---|---|---|
| 3-1. OCCエクステンションの構造に合うか | `OCC_STRUCTURE` | 3-2. |
| 3-2. OCC AddOnとしてインストールされているか | `OCC_STRUCTURE` | 3-3. |
| 3-3. OCCモジュールに依存しているか | `OCC_RELATED` | 3-4. |
| 3-4. OCC専用の要素を使っているか | `OCC_RELATED` | `NOT_OCC`。エクステンションのファイル一覧を確認できなかった場合は`UNDETERMINED` |

- 3-1.の2つの条件のうち片方だけ合う場合は、それを`OCC_RELATED`の手がかりとして残し、3-2.に進む。3-2.で`OCC_STRUCTURE`にならなければ`OCC_RELATED`に分類する。
- 3-1.と3-2.は、公式ドキュメントが定めたOCCへのつなぎ方（新しい方式のOCCエクステンション、以前の方式のOCC AddOn）の構造規則である。3-3.と3-4.は、その規則に合わないものから手がかりを探す、このドキュメントの判断である。

### 3-1. OCCエクステンションの構造に合うか → `OCC_STRUCTURE`

公式ドキュメントの規則は次のとおり。[O1]

- OCCエクステンションは`yocc`テンプレートでextgenして作り、**名前は`occ`で終わる必要がある**（例：`xyzocc`）。
- OCCエクステンションはウェブエクステンションではなく、独自のウェブコンテキストを持たない。
- `commercewebservices`のSpring設定には、すべてのOCCエクステンションのBean定義を読み込むimport文がある。

```xml
<import resource="classpath*:/occ/v2/*occ/web/spring/*-web-spring.xml"/>
```

**このドキュメントの判断**：次の2つの条件を両方満たせば`OCC_STRUCTURE`に分類する。

- 3-1-1. 名前が`occ`で終わる。
- 3-1-2. `resources/occ/v2/<エクステンション名>/web/spring/`の下に、`-web-spring.xml`で終わるファイルがある。

両方の条件が必要な理由は次のとおり。
- 名前だけ`occ`で終わり、3-1-2.のファイルがなければ、上のimportにかかる設定がない。
- 3-1-2.のファイルがあっても、名前が`occ`で終わらなければ、importのパターン（`*occ`）に合わない。

片方だけ合う場合は`OCC_RELATED`の手がかりとして残し、3-2.に進む。3-2.で`OCC_STRUCTURE`にならず`OCC_RELATED`に分類された場合は、作りかけなのか別の用途なのかを人が確認する。

### 3-2. OCC AddOnとしてインストールされているか → `OCC_STRUCTURE`

公式ドキュメントの規則は次のとおり。[O4 (deprecated)][o4]

- OCC AddOnは`yoccaddon`テンプレートでextgenして作る。
- `addoninstall`で`-DaddonStorefront.ycommercewebservices=<OCCウェブサービスエクステンション>`を指定してインストールする。
- `addoninstall`スクリプトは、**Commerce Web Servicesの`extensioninfo.xml`にAddOnの項目を追加**する。
- AddOnの`resources/<AddOn名>/web/spring/<AddOn名>-web-spring.xml`に、OCCウェブサービスのウェブコンテキストに追加されるBeanを定義する。

**このドキュメントの判断**：まず、そのエクステンションがAddOnかどうかを確認する。AddOnはウェブ部分を`acceleratoraddon`フォルダに置く。[O4 (deprecated)][o4] OCCウェブサービスエクステンションはAddOnではないエクステンションも`requires-extension`で要求できるため、`acceleratoraddon`フォルダがないエクステンションはこの規則では判断しない。

次に、AddOnがどちらにインストールされたかは、**どのエクステンションの`extensioninfo.xml`に`requires-extension`として入っているか**で区別する。

| AddOnを`requires-extension`として持つエクステンション | 分類 |
|---|---|
| `commercewebservices`、または`ycommercewebservices`で作ったプロジェクトのウェブサービスエクステンション | `OCC_STRUCTURE`（OCC AddOn） |
| storefrontエクステンション（例：`mstorefront`） | storefrontのAddOn。OCC関連の手がかりが別になければ`NOT_OCC` |
| 両方 | `OCC_STRUCTURE`。storefront側にもインストールされていることを根拠に一緒に残す |

`addoninstall`の実行履歴は残らないため、実際の`extensioninfo.xml`を確認する。

`ycommercewebservices`で作ったプロジェクトのウェブサービスエクステンションは名前が自由なため、名前では探せない。**このドキュメントの判断**：3-3.の依存関係と4.のパス（`web/addonsrc`など）で探す。

### 3-3. OCCモジュールに依存しているか → `OCC_RELATED`

公式ドキュメントによると、エクステンションが別のエクステンションの型や機能を使うときは、`extensioninfo.xml`に`requires-extension`で依存を宣言する。[O7]

**このドキュメントの判断**：次のいずれかに当てはまれば`OCC_RELATED`に分類する。

| 手がかり | 理由 |
|---|---|
| `commercewebservices`または`commercewebservicescommons`を`requires-extension`として持つ | OCCの機能やDTO・マッパーを使うために依存した可能性が高い |
| このエクステンションを要求しているのがOCCエクステンション（`OCC_OFFICIAL`、`OCC_STRUCTURE`）だけである | OCCのための部品である可能性が高い |
| `web/addonsrc/<OCC AddOn名>/`（OCC AddOnのビルド時のコピー）を持っている | OCC AddOnがインストールされたOCCウェブサービスエクステンションである可能性がある（4-3.） |

- `webservicescommons`（Web Services Commonsモジュール）への依存だけではOCCとみなさない。このモジュールがOCC専用かどうかは公式ドキュメントで確認できなかった。
- 依存関係は`extension-activation.csv`（`dependencies`列）、`dependencies.csv`、`reverse-dependencies.csv`で確認できる。

### 3-4. OCC専用の要素を使っているか → `OCC_RELATED`

3-1.～3-3.に当てはまらなければ、ファイルの内容からOCC専用の要素を探す（5.）。1つでもあれば`OCC_RELATED`に分類する。何もなければ`NOT_OCC`である。ただし、エクステンションのファイル一覧を確認できなかった場合は`UNDETERMINED`である。

---

## 4. ファイルのパスで判断する

エクステンション内のどのファイルがOCCの部分かを、パスで区別する。4-1.と4-2.のパスは3-1.（OCCエクステンションの構造）、3-2.（AddOnかどうか）の条件で、4-3.は3-2.でOCCウェブサービスエクステンションを探すときと、3-3.の手がかりに使う。分類を終えた後、どのファイルがOCCの部分かを見るときにも使う。

### 4-1. OCCエクステンション内の場所

| 場所 | 内容 | 根拠 |
|---|---|---|
| `src/` | REST Controllerと関連クラス。`<エクステンションのパッケージ>.controllers`パッケージのControllerは、Commerce Web ServicesのSpringウェブコンテキストに自動で追加される | [O1] |
| `resources/occ/v2/<エクステンション名>/web/spring/*-web-spring.xml` | `commercewebservices`のウェブコンテキストにimportされるBean定義 | [O1] |
| `resources/occ/v2/<エクステンション名>/messages` | OCCエクステンションの多言語メッセージ | [O1] |
| `resources/impex` | 規則に合う場合にだけロードされるImpEx。OCC専用とは言えない | [O1] |

### 4-2. OCC AddOn内の場所

| 場所 | 内容 | 根拠 |
|---|---|---|
| `resources/<AddOn名>/web/spring/<AddOn名>-web-spring.xml` | OCCウェブサービスのウェブコンテキストに追加されるAddOnのウェブコンテキスト | [O4 (deprecated)][o4] |
| `acceleratoraddon/web/src` | Controller。`<AddOnのパッケージ>.controllers`パッケージなら、Commerce Web ServicesのSpringウェブコンテキストに自動で追加される | [O4 (deprecated)][o4] |

### 4-3. ビルド時にコピーされてできるファイル

ビルド時に、AddOnの`acceleratoraddon`フォルダのファイルがインストール先のエクステンションにコピーされる。コピー先は次の2か所である。[O4 (deprecated)][o4]

- `web/addonsrc`：ソースコード
- `web/webroot/WEB-INF/<resourceDir>/addons`：メッセージバンドル（`messages`）、キャッシュ設定（`cache`）など

**このドキュメントの判断**：OCCウェブサービスエクステンション内の`web/addonsrc/<AddOn名>/`は、OCC AddOnのコピーである。元はAddOn側にあるため、元の側で判断する。`resource-files.csv`では`generated_source`=`TRUE`、`original_extension`=AddOn名として出る。逆に、名前の分からないエクステンションの中に`web/addonsrc/<OCC AddOn名>/`があれば、そのエクステンションはOCCウェブサービスエクステンションの可能性がある（3-2.、3-3.）。

---

## 5. ファイルの内容で判断する（Java、Spring XML）

| 探すもの | 意味 | 根拠 |
|---|---|---|
| `@WsDTOMapping`アノテーション | ウェブサービスのマッピング専用のOrika converter、mapper、filter。`DefaultDataMapper`はこのアノテーションが付いたBeanだけを登録する | [O5] |
| `AbstractCustomMapper`を継承したクラス | ウェブサービスのマッピング用のカスタムmapper（`webservicescommons`） | [O5] |
| Spring XMLの`<bean parent="fieldMapper">` | ウェブサービスのマッピングのフィールド名マッピング | [O5] |
| `...WsDTO`クラスを返すController | OCCのレスポンスDTOを返すREST Controller | [O1] [O4 (deprecated)][o4]（例のコード） |

**このドキュメントの判断**：`WsDTO`で終わるクラス名は、公式ドキュメントの例（`NewResourceWsDTO`、`PaymentDetailsWsDTO`、`SpellingSuggestionWsDTO`）で使われている命名規則である。ただし、この命名規則を強制する根拠は見つからなかったため、**手がかりとしてだけ使い、確定の根拠には使わない。**

### OCC専用に分類しないもの

| 対象 | 理由 | 根拠 |
|---|---|---|
| Facade、Dataオブジェクト、Converter・Populator | OCCはCommerce FacadeをRESTで公開する側で、FacadeはConverter・PopulatorでDataオブジェクトを作る。Accelerator storefrontも同じFacadeを使う | [O1] [O3 (deprecated)][o3] [O6] |
| Acceleratorの画面リソース（`jsp`、`tag`、`less`など） | storefrontの画面リソース。OCC AddOnではこの部分が必要ない場合があると公式ドキュメントに書かれている | [O4 (deprecated)][o4] |

---

## 6. 要否の検討に渡す情報

分類は検討の入口にすぎず、必要かどうかは別に判断する。検討に使えるよう、エクステンションごとに次の情報を一緒に記録する。

| 記録するもの | 確認方法 | 検討での使い方 |
|---|---|---|
| 分類ラベルと根拠 | 2.、3. | 根拠が公式ドキュメントか、構造か、手がかりだけか |
| 有効化された経緯 | `extension-activation.csv`の`selection_status`（`EXPLICIT`/`AUTOLOAD`/`PLATFORM`/`DEPENDENCY`/`NOT_SELECTED`/`UNKNOWN`）と`selected_by` | `localextensions.xml`に直接書かれているか、別のエクステンションの依存や自動ロードで入ったか。どういう経緯で入ったか分からないときの出発点になる。`NOT_SELECTED`なら有効化されていないエクステンションなので、外してよいかの検討対象になる。`UNKNOWN`なら、設定やスキャンに問題があって有効かどうかを判断できなかったものである |
| このエクステンションを要求しているエクステンション | `reverse-dependencies.csv`、`extension-activation.csv`の`selected_dependent_count` | 外すと影響を受けるエクステンション |
| このエクステンションが要求しているエクステンション | `dependencies.csv` | 一緒に入ってくるエクステンション |
| 場所 | `extension-activation.csv`の`relative_dir`、`platform_extension` | SAPの配布物か、プロジェクトが作ったものかを区別する手がかり |
| OCC AddOnならdeprecatedかどうか | [O2 (deprecated)][o2] | AddOn方式のOCC v2は2205からdeprecatedで、削除スケジュールが発表されている |

**このドキュメントの判断**：場所は手がかりにすぎない。プロジェクトがSAPの配布物をコピーして`bin/custom`の下に置いた場合もあるため、場所だけで出どころを決めない。

---

## 7. 限界

- 静的な判断である。実際にAPIが公開されているかは、サーバーを起動して呼び出すか、APIドキュメントの画面で確認する必要がある。
- 3-1.のimportパターンは、`commercewebservices`のデフォルトのSpring設定が基準である。プロジェクトでウェブコンテキストの設定を変えていれば、その設定を別に確認する。Controllerを`controllers`パッケージの外に置いている場合も、ウェブコンテキストの設定を変えている可能性がある。[O1] [O4 (deprecated)][o4]
- 5.の要素がないOCCのクラスもありうる。5.は「あればOCC関連」であって、「なければOCCではない」ではない。したがって`NOT_OCC`は「この方法ではOCC関連の根拠が見つからなかった」という意味である。
- `OCC_RELATED`は確定ではない。人がソースを見て確認する。

## 出典

| 番号 | ドキュメント | このドキュメントで使った内容 |
|---|---|---|
| [O1] | [Creating an OCC Extension for OCC Web Services (2211)][o1] | `commercewebservices`の役割、OCCエクステンションの命名規則、ディレクトリ構成、importパターン、`controllers`パッケージ |
| [O2 (deprecated)][o2] | [Deprecated AddOn-Based OCC V2 Extensions - Removal from SAP Commerce Cloud 2211 in 2027][o2] | AddOn方式のOCC v2のdeprecatedと、削除予定のAddOn名 |
| [O3 (deprecated)][o3] | [OCC AddOn-based Architecture (2211)][o3] | `commercewebservicescommons`、`ycommercewebservices`、`ycommercewebservicestest`の役割、Controller → Facade → DTO変換の流れ |
| [O4 (deprecated)][o4] | [Creating an AddOn for OCC Web Services (2211)][o4] | OCC AddOnの構成、`yoccaddon`、`addoninstall`、ビルド時のコピー先 |
| [O5] | [Extending Orika (2205)][o5] | `@WsDTOMapping`、`AbstractCustomMapper`、`fieldMapper` |
| [O6] | [Converters and Populators][o6] | Facade、Dataオブジェクト、Converter・Populatorの関係 |
| [O7] | [Extension Dependencies][o7] | `requires-extension`の意味（別のエクステンションの型と機能への依存） |
| [O8] | [Extensions and AddOns (2211)][o8] | `commercewebservices`、`commercewebservicescommons`、`b2bocc`、旧来のOCC AddOnとテンプレートの役割 |
| [O9] | [OCC Extension-Based Architecture (2211)][o9] | `commercewebservices`とOCCエクステンションの依存、ウェブコンテキストの統合構造 |
| [O10] | [cmsocc Extension (2205)][o10] | `cmsocc`がCMSのページ・コンポーネントをOCCで取得するエクステンションであること |
| [O11] | [WCMS Module Architecture (2211)][o11] | `cmsocc`、`cmsfacades`、`cmswebservices`の役割の区別 |
| [O12] | [acceleratorocc Extension (2211)][o12] | `acceleratorocc`がCore Acceleratorの機能をOCCで公開すること |
| [O13] | [Commerce Webservices API (2211)][o13] | SOP決済とmerchant callbackの説明と、`acceleratorocc`とのつながり |
| [O14] | [Customer Service (Composable Storefront 2211)][o14] | Customer Service機能に`customerticketingocc`が必要であること |
| [O15] | [yocc Extension (2205)][o15] | OCCエクステンションのテンプレート、名前の`occ`接尾辞、`commercewebservices`への依存 |
| [O16 (deprecated)][o16] | [Omni Commerce Connect (2211)][o16] | AddOn方式のOCC v2のdeprecatedの状態と、extension方式での実装の推奨 |

[o1]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/8ef2d8d7baf1443dbed3affb49606adf.html
[o2]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/4a4f5d0d120340fc837106e68b894d74.html
[o3]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/8c187271866910149a22ac90eadaa3ad.html
[o4]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/8b96a80f8669101482d4f3c1e27b4eb6.html
[o5]: https://help.sap.com/docs/SAP_COMMERCE/9d346683b0084da2938be8a285c0c27a/47f279e6520c4f15840f1254573b8a26.html
[o6]: https://help.sap.com/docs/SAP_COMMERCE/9d346683b0084da2938be8a285c0c27a/8b937ff886691014815fcd31ff1de47a.html
[o7]: https://help.sap.com/docs/SAP_COMMERCE/b490bb4e85bc42a7aa09d513d0bcb18e/8bbf3a9d86691014aa4189bf3ac0eb88.html
[o8]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/8bc0c14886691014a0d4f274a720596f.html
[o9]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/d46d19516961438f8939718e87ed787b.html?locale=en-US
[o10]: https://help.sap.com/docs/PRODUCT_ID/9d346683b0084da2938be8a285c0c27a/b5a3f3e726424689867ecbbd7de22230.html
[o11]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/e1391e5265574bfbb56ca4c0573ba1dc/4cf11877c72143419a948f06943c62d3.html
[o12]: https://help.sap.com/docs/PRODUCT_ID/7e47d40a176d48ba914b50957d003804/bb335304972d47a2857b941741d3a3d3.html?locale=en-US&state=PRODUCTION&version=v2211
[o13]: https://help.sap.com/doc/02b60a4c6e774a73aa55b15886d75016/2211/en-US/index.html
[o14]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/6c7b98dbe68f4a508cac17a207182f4c/7ecc65667bf34f19a2d4917fc18642f7.html
[o15]: https://help.sap.com/docs/SAP_COMMERCE/9d346683b0084da2938be8a285c0c27a/9136088a207c4fc1bb5ec2b53c462b23.html
[o16]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/8c19ab00866910148f87bf32d4a60d38.html?locale=en-US&q=occ
