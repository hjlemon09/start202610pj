# extension-resource-analyzer `resource-files.csv` 項目説明

extension-resource-analyzer の結果ファイル `resource-files.csv` に出力される各項目の説明です。

## このファイルについて

- 出力先: `reports/yyyyMMdd_HHmmss_<一意な値>/resource-files.csv`(実行ごとにフォルダを作成)
- 行の単位: 調査対象 extension のフォルダ配下にある**通常ファイル 1 つにつき 1 行**(リソース全数調査の本体の結果)。
  - `extensioninfo.xml`、隠しファイル、ビルド成果物(`classes` など)も含みます。除外したいフォルダは `Execute.java` の EDIT HERE の `EXCLUDED_DIRS` で指定します。
  - フォルダ自体は行になりません。
- 調査対象:
  - 既定(`ONLY_ACTIVE_EXTENSIONS = true`)では、事前に解析した extension の有効化状況をもとに、**有効化された extension だけ**です。
  - `ONLY_ACTIVE_EXTENSIONS = false` の場合は、有効かどうかに関係なく、インストール環境で見つかったすべての extension です。
- 並び順: 対象 extension の順に出力します。各 extension 内では、フォルダごとに「ファイル → サブフォルダ」の順にたどり、ファイルとサブフォルダはそれぞれ名前順です。
- 形式: UTF-8(BOM 付き)、改行 CRLF、すべての値をダブルクォートで囲みます。
- SAP Commerce のフォルダは読み取るだけで、変更しません。

## 列一覧

| # | 列名 | 内容 | 値の例 |
|---|---|---|---|
| 1 | `extension` | ファイルが属する extension 名 | `shop` |
| 2 | `extension_relative_dir` | ファイルが属する extension のフォルダの、hybris フォルダ(`HYBRIS_HOME`)からの相対パス(区切りは `/`)。hybris フォルダの外にある extension は空 | `bin/custom/shop` |
| 3 | `selection_status` | extension がどのように選択されたか(下の「selection_status の値」参照) | `EXPLICIT` |
| 4 | `reason` | 選択された理由の説明(`selection_status` ごとに固定の文言) | `Declared in localextensions.xml` |
| 5 | `selected_by` | 選択の根拠となった対象(下の「selection_status の値」参照) | `shop`、`platform/ext` |
| 6 | `core_module` | extension の `extensioninfo.xml` に `<coremodule>` が宣言されているか | `true` / `false` |
| 7 | `web_module` | extension の `extensioninfo.xml` に `<webmodule>` が宣言されているか | `true` / `false` |
| 8 | `platform_extension` | extension が `bin/platform/ext` 配下にあるか(他の extension より先にロードされる) | `true` / `false` |
| 9 | `file_path` | ファイルの絶対パス(正規化済み) | `C:\hybris\bin\custom\shop\web\webroot\WEB-INF\views\page.jsp` |
| 10 | `relative_path` | extension フォルダからの相対パス(区切りは `/`) | `web/webroot/WEB-INF/views/page.jsp` |
| 11 | `file_name` | ファイル名(フォルダを除いた部分) | `page.jsp` |
| 12 | `file_extension` | ファイル拡張子(下の「file_extension の規則」参照) | `jsp` |
| 13 | `top_dir` | extension フォルダ直下のフォルダ名(`relative_path` の最初の要素)。extension フォルダ直下のファイルは空 | `web`、`resources`、`src` |
| 14 | `size_bytes` | ファイルサイズ(バイト) | `1024` |
| 15 | `generated_source` | ビルド時に別の extension からコピーされて生成されたファイルか。`relative_path` が `web/addonsrc/` または `web/commonwebsrc/` で始まれば `TRUE`、それ以外は `FALSE` | `TRUE` / `FALSE` |
| 16 | `original_extension` | `generated_source` が `TRUE` のとき、コピー元の extension 名(`web/addonsrc/{extension名}/…`、`web/commonwebsrc/{extension名}/…` の `{extension名}` の部分)。`FALSE` のときは空。`web/addonsrc` などの直下にあるファイルは空 | `acceleratorstorefrontcommons` |

- 15・16 列目について: `web/addonsrc` は AddOn の `acceleratoraddon/web/src` が、`web/commonwebsrc` は `acceleratorstorefrontcommons` の `commonweb/src` が、ビルド時にコピーされてできるフォルダです。ここを直接修正してもビルドで上書きされるため、修正はコピー元(`original_extension`)で行います。
- 3〜8 列目は extension 単位の値です。同じ extension のファイルにはすべて同じ値が入ります。値は事前に行った extension の有効化状況の解析結果をそのまま写したもので、解析結果にその項目がない場合は空です。

## `selection_status` の値

| 値 | 意味 | `reason` の文言 | `selected_by` の内容 |
|---|---|---|---|
| `EXPLICIT` | `localextensions.xml` の `<extension name="…">` または `<extension dir="…">` で指定された | `Declared in localextensions.xml` | `dir` 指定ならその `dir` の値、`name` 指定ならその名前 |
| `AUTOLOAD` | `<path autoload="true">` の検索範囲内で見つかった | `path autoload=true` | その `<path>` のフォルダ |
| `PLATFORM` | `<extensions autoload>` が `true`(省略時の既定値)で、`bin/platform/ext` 配下にある | `Default platform/ext autoload` | `platform/ext` |
| `DEPENDENCY` | 選択済み extension の `requires-extension` をたどって含まれた | `Required by selected extension` | その extension を要求した extension 名 |
| `NOT_SELECTED` | 定義はあるが選択されていない(`ONLY_ACTIVE_EXTENSIONS = false` のときだけ出ます) | `Not selected by modeled configuration rules` | (空) |
| `UNKNOWN` | 設定を完全には解析できず、選択されたかどうか判断できない(`ONLY_ACTIVE_EXTENSIONS = false` のときだけ出ます) | `Selection is incomplete; see activation-issues.csv` | (空) |

## `file_extension` の規則

ファイル名の**最後の `.` より後ろ**を**小文字**にした値です。

| ファイル名 | `file_extension` | 理由 |
|---|---|---|
| `items.xml` | `xml` | 通常 |
| `Logo.SVG` | `svg` | 小文字に変換 |
| `app.tar.gz` | `gz` | 最後の `.` より後ろだけ |
| `README` | (空) | `.` がない |
| `.gitignore` | (空) | `.` が先頭にしかない |
| `trailing.` | (空) | `.` が末尾にある |

## 一覧に出ないもの

次のものは `resource-files.csv` には出ません(`INCLUDE_NESTED_EXTENSIONS = false` で出力した場合)。

| 種類 | 内容 |
|---|---|
| 別の extension のフォルダ | 対象フォルダの中にある、自分の `extensioninfo.xml` を持つ別の extension のフォルダ(例: extension `aaa` のフォルダ `bin/custom/aaa` の中に、別の extension `bbb` のフォルダ `bin/custom/aaa/bbb` がある場合)。このフォルダの中のファイルは、外側の extension(`aaa`)のファイルとしては出ません。中の extension(`bbb`)も調査対象であれば、`bbb` のファイルとして出ます。 |
| 除外フォルダ | `EXCLUDED_DIRS` に指定した名前のフォルダ(大文字小文字は区別しません) |
| リンク | シンボリックリンクやジャンクション(たどりません) |
| その他 | 通常ファイルでもフォルダでもないもの |
| 読み取り失敗 | 一覧や属性を読み取れなかったパス |
