# extension-resource-analyzer `resource-files.csv` 項目説明

extension-resource-analyzer の結果ファイル `resource-files.csv` に出力される各項目の説明です。

## このファイルについて

- 出力先: `reports/yyyyMMdd_HHmmss_<一意な値>/resource-files.csv`(実行ごとにフォルダを作成)
- 行の単位: 調査対象 extension のフォルダ配下にある**通常ファイル 1 つにつき 1 行**(リソース全数調査の本体の結果)。
  - `extensioninfo.xml`、隠しファイル、ビルド成果物(`classes` など)も含みます。除外したいフォルダは `Execute.java` の EDIT HERE の `EXCLUDED_DIRS` で指定します。
  - フォルダ自体は行になりません。
- 調査対象:
  - 既定(`ONLY_ACTIVE_EXTENSIONS = true`)では、extension-analyzer の最新結果で**有効化された extension だけ**です。
  - `ONLY_ACTIVE_EXTENSIONS = false` の場合は、有効かどうかに関係なく、extension-analyzer が見つけたすべての extension です。
- 並び順: 対象 extension の順に出力します。各 extension 内では、フォルダごとに「ファイル → サブフォルダ」の順にたどり、ファイルとサブフォルダはそれぞれ名前順です。
- 形式: UTF-8(BOM 付き)、改行 CRLF、すべての値をダブルクォートで囲みます。
- SAP Commerce のフォルダは読み取るだけで、変更しません。

## 列一覧

| # | 列名 | 内容 | 値の例 |
|---|---|---|---|
| 1 | `extension` | ファイルが属する extension 名 | `shop` |
| 2 | `file_path` | ファイルの絶対パス(正規化済み) | `C:\hybris\bin\custom\shop\web\webroot\WEB-INF\views\page.jsp` |
| 3 | `relative_path` | extension フォルダからの相対パス(区切りは `/`) | `web/webroot/WEB-INF/views/page.jsp` |
| 4 | `file_name` | ファイル名(フォルダを除いた部分) | `page.jsp` |
| 5 | `file_extension` | ファイル拡張子(下の「file_extension の規則」参照) | `jsp` |
| 6 | `top_dir` | extension フォルダ直下のフォルダ名(`relative_path` の最初の要素)。extension フォルダ直下のファイルは空 | `web`、`resources`、`src` |
| 7 | `size_bytes` | ファイルサイズ(バイト) | `1024` |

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

次のものは `resource-files.csv` には出ません。理由は同じフォルダの `skipped-paths.csv` に記録されます。

| `skipped-paths.csv` の `kind` | 内容 |
|---|---|
| `NESTED_EXTENSION` | 対象フォルダの中にある、自分の `extensioninfo.xml` を持つ別の extension のフォルダ(例: `bin/platform` の中の `bin/platform/ext/*`)。既定では中に入りません。その extension が対象ならその extension 自身として一覧に出ます。`INCLUDE_NESTED_EXTENSIONS = true` にすると外側の extension のファイルとしても出ます(同じファイルが 2 回出ることがあります)。 |
| `EXCLUDED_DIR` | `EXCLUDED_DIRS` に指定した名前のフォルダ(大文字小文字は区別しません) |
| `LINK` | シンボリックリンクやジャンクション(たどりません) |
| `OTHER` | 通常ファイルでもフォルダでもないもの |

読み取りに失敗したパスは `scan-failures.csv` に記録され、一覧には出ません。

## 関連ファイル(同じ結果フォルダ)

| ファイル | 内容 |
|---|---|
| `target-extensions.csv` | 対象 extension ごとの調査結果(`status`: `SCANNED` 以外の extension はファイルが一覧に出ていません)、`selection_status`(有効かどうか)、ファイル数、バイト数 |
| `file-extension-counts.csv` | extension × ファイル拡張子ごとのファイル数とバイト数 |
| `file-extension-totals.csv` | ファイル拡張子ごとの合計(ファイル数、その拡張子が出た extension 数、バイト数) |
| `summary.csv` | 使用した extension-analyzer の結果、`hybris_home`、対象の範囲(`target_mode`、`only_active_extensions`)、合計ファイル数などの設定と集計 |

## 読むときの注意

- 実行時点のファイルの状態です。ビルド(`ant`)の前後で `classes` などの成果物の有無が変わります。
- `target-extensions.csv` で `status` が `SCANNED` 以外(`NOT_ACTIVE`、`UNKNOWN_EXTENSION`、`FOLDER_NOT_FOUND` など)の extension は、ファイルが一覧に出ていません。
- `scan-failures.csv` に行がある場合、一覧は不完全です。
