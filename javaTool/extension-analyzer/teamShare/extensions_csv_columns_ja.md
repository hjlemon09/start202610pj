# extension-analyzer `extensions.csv` 項目説明

extension-analyzer の結果ファイル `extensions.csv` に出力される各項目の説明です。

## このファイルについて

- 出力先: `reports/yyyyMMdd_HHmmss_<一意な値>/extensions.csv`(実行ごとにフォルダを作成)
- 行の単位: **有効化(選択)された extension だけ**を 1 extension につき 1 行。並びは extension 名の順です。
  - 選択されなかった extension(`NOT_SELECTED`)や判定できなかった extension(`UNKNOWN`)は含みません。これらも含む全件は `extension-activation.csv` を参照してください(列は本ファイルの全列 + 末尾の `basis`)。
- 形式: UTF-8(BOM 付き)、改行 CRLF、すべての値をダブルクォートで囲みます。
- 判定方法: `HYBRIS_HOME` 配下のすべての `extensioninfo.xml` を探し、`localextensions.xml` の規則で選択されるかを**静的に推定**したものです。稼働中のサーバーやビルド結果は確認していません。
- 複数の値を持つ列は `;` 区切りです。

## 列一覧

| # | 列名 | 内容 | 値の例 |
|---|---|---|---|
| 1 | `extension` | extension 名(`extensioninfo.xml` の `<extension name>`) | `shop` |
| 2 | `selection_status` | 選択された理由の種類(下の「selection_status の値」参照) | `EXPLICIT` |
| 3 | `reason` | 選択された理由の説明(`selection_status` ごとに固定の文言) | `Declared in localextensions.xml` |
| 4 | `selected_by` | 選択の根拠となった対象(下の表参照) | `shop`、`platform/ext` |
| 5 | `relative_dir` | `HYBRIS_HOME` からの相対フォルダ(`/` 区切り)。`HYBRIS_HOME` の外にある場合は絶対パス | `bin/custom/shop` |
| 6 | `xml_path` | `extensioninfo.xml` の絶対パス | `C:\hybris\bin\custom\shop\extensioninfo.xml` |
| 7 | `core_module` | `<coremodule>` が宣言されているか | `true` / `false` |
| 8 | `web_module` | `<webmodule>` が宣言されているか | `true` / `false` |
| 9 | `webroot` | `<webmodule>` の `webroot` 属性の値(URL のコンテキストパス)。宣言がなければ空 | `/shop` |
| 10 | `direct_dependency_count` | `<requires-extension>` の数(直接の依存のみ) | `2` |
| 11 | `dependencies` | `<requires-extension>` の名前一覧(宣言順、`;` 区切り) | `core;commerceservices` |
| 12 | `selected_dependent_count` | この extension を直接 `requires-extension` している**選択済み** extension の数 | `1` |
| 13 | `missing_dependency_count` | 依存しているが、スキャンで `extensioninfo.xml` が見つからなかった extension の数。`0` 以外なら `missing-dependencies.csv` を確認 | `0` |
| 14 | `load_prior_to` | `<meta key="load-prior-to" value="…"/>` に書かれた名前(`;` 区切り)。なければ空 | `other` |
| 15 | `platform_extension` | `bin/platform/ext` 配下にあるか(他の extension より先にロードされる) | `true` / `false` |
| 16 | `dependency_cycle_group` | `requires-extension` の循環グループ番号(`cycles.csv` の番号)。`0` は循環なし | `0` |
| 17 | `load_order_cycle` | 選択済み extension 間の requires / load-prior-to 関係が循環しているか。`true` の場合、循環内の extension 同士のロード順は未確定 | `false` |

## `selection_status` の値

`extensions.csv` に出るのは選択された 4 種類だけです。

| 値 | 意味 | `reason` の文言 | `selected_by` の内容 |
|---|---|---|---|
| `EXPLICIT` | `localextensions.xml` の `<extension name="…">` または `<extension dir="…">` で指定された | `Declared in localextensions.xml` | `dir` 指定ならその `dir` の値、`name` 指定ならその名前 |
| `AUTOLOAD` | `<path autoload="true">` の検索範囲内で見つかった | `path autoload=true` | その `<path>` のフォルダ |
| `PLATFORM` | `<extensions autoload>` が `true`(省略時の既定値)で、`bin/platform/ext` 配下にある | `Default platform/ext autoload` | `platform/ext` |
| `DEPENDENCY` | 選択済み extension の `requires-extension` をたどって含まれた | `Required by selected extension` | その extension を要求した extension 名 |

- 複数の経路で選択される場合は、最初に決まった根拠を 1 つだけ記録します。直接指定(`EXPLICIT`)が自動ロードより優先されます。
- 参考: `extension-activation.csv` だけに出る値として `NOT_SELECTED`(どの規則にも該当しない)と `UNKNOWN`(設定やスキャンに問題があり判定できない。`activation-issues.csv` 参照)があります。

## 読むときの注意

- **スキャンが不完全な場合**: `summary.csv` の `scan_complete` が `false` のときは、読み取れなかった `extensioninfo.xml` があります(`scan-failures.csv` 参照)。その extension は一覧に出ません。
- **選択判定が不完全な場合**: `summary.csv` の `selection_complete` が `false` のときは、`localextensions.xml` の解釈に問題があります(`activation-issues.csv` 参照)。
- **ロード順**: 本ファイルにはロード順の列はありません。順序が保証されるペアは `extension-load-order.csv` を参照してください。そこにないペアは順序未確定です。
- **同名 extension**: 同じ名前の `extensioninfo.xml` が複数ある場合、本ファイルには実際に使われる定義 1 つだけが出ます。使われなかった定義は `extension-duplicates.csv` を参照してください。
- 実行時点のインストール状態です。`extensioninfo.xml` や `localextensions.xml` を変更したら再実行してください。

## 根拠ドキュメント(SAP Help)

- [Configuration Options in localextensions.xml](https://help.sap.com/docs/SAP_COMMERCE/b490bb4e85bc42a7aa09d513d0bcb18e/cce26d8ef435425fb9e054d91794148c.html)
- [Extension Dependencies](https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/20125f0eca6340dba918bda360e3cdfa/8bbf3a9d86691014aa4189bf3ac0eb88.html)
