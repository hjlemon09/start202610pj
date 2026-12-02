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
| 3 | `file_path` | ファイルの絶対パス(正規化済み) | `C:\hybris\bin\custom\shop\web\webroot\WEB-INF\views\page.jsp` |
| 4 | `relative_path` | extension フォルダからの相対パス(区切りは `/`) | `web/webroot/WEB-INF/views/page.jsp` |
| 5 | `file_name` | ファイル名(フォルダを除いた部分) | `page.jsp` |
| 6 | `file_extension` | ファイル拡張子(下の「file_extension の規則」参照) | `jsp` |
| 7 | `top_dir` | extension フォルダ直下のフォルダ名(`relative_path` の最初の要素)。extension フォルダ直下のファイルは空 | `web`、`resources`、`src` |
| 8 | `size_bytes` | ファイルサイズ(バイト) | `1024` |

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
