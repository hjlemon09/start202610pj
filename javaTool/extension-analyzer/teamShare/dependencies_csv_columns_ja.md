# `dependencies.csv` 項目説明

`dependencies.csv` の各項目の説明です。

## 作成の経緯

SAP Commerce の設置フォルダ(`HYBRIS_HOME`)配下にあるすべての `extensioninfo.xml` を読み取り、そこに書かれた `<requires-extension>` を集めて作成しました。あわせて `localextensions.xml` の規則に照らし、依存を宣言している extension が有効化(選択)されるかどうかを判定して付記しています。いずれもファイルの記述から静的に推定したもので、稼働中のサーバーやビルド結果は確認していません。

## このファイルについて

- 内容: 各 extension の `extensioninfo.xml` に書かれた `<requires-extension name="…"/>`(直接の依存宣言)を、「依存する側 → 依存される側」の組として一覧にしたものです。
- 行の単位: **`requires-extension` 1 件につき 1 行**(依存関係の矢印 1 本 = 1 行)。
- 対象範囲: `HYBRIS_HOME` 配下で見つかった**すべての extension 定義**が対象です。有効化(選択)されているかどうかは問いません。選択状態は `source_selection_status` 列で区別します。
  - 同じ名前の extension 定義が複数ある場合は、採用された 1 つの定義だけを対象にします。
- 並び順: `source_extension` の名前順、同じ `source_extension` の中では `dependency_extension` の名前順です(宣言順ではありません)。
  - 同じ依存先が 1 つの `extensioninfo.xml` 内で重複して宣言されていても 1 行にまとめます。
- 形式: UTF-8(BOM 付き)、改行 CRLF、すべての値をダブルクォートで囲みます。
- ここでの「依存」は XML 上の宣言だけで、Java のメソッド呼び出しや Spring Bean の参照などは含みません。
- **間接的な依存は出力しません。** A → B → C の場合、`A → B` と `B → C` の 2 行が出力され、`A → C` の行はありません。

## 列一覧

| # | 列名 | 内容 | 値の例 |
|---|---|---|---|
| 1 | `source_extension` | 依存を宣言している側(`requires-extension` を書いている側)の extension 名 | `shop` |
| 2 | `source_relative_dir` | `source_extension` のフォルダ。`HYBRIS_HOME` からの相対パス(`/` 区切り)。`HYBRIS_HOME` の外にある場合は絶対パス | `bin/custom/shop` |
| 3 | `source_selection_status` | `source_extension` の選択状態(下の「source_selection_status の値」参照) | `EXPLICIT` |
| 4 | `dependency_extension` | 依存される側(`<requires-extension name="…">` に書かれた名前) | `commerceservices` |
| 5 | `dependency_relative_dir` | `dependency_extension` のフォルダ(形式は `source_relative_dir` と同じ)。依存先が見つからなかった場合(`NOT_FOUND`)は空 | `bin/modules/commerce-services/commerceservices` |
| 6 | `status` | 依存先の `extensioninfo.xml` がスキャンで見つかったか(下の「status の値」参照) | `FOUND` |
| 7 | `cycle_group` | この依存関係が循環の一部である場合、その循環グループ番号(1 から)。循環でなければ `0`(下の「cycle_group について」参照) | `0` |

## `source_selection_status` の値

依存を宣言している側(`source_extension`)が `localextensions.xml` の規則で選択されるかどうかと、その理由です。

| 値 | 意味 | ロードされるか |
|---|---|---|
| `EXPLICIT` | `localextensions.xml` の `<extension name="…">` または `<extension dir="…">` で指定された | される |
| `AUTOLOAD` | `<path autoload="true">` の検索範囲内で見つかった | される |
| `PLATFORM` | `<extensions autoload>` が `true`(省略時の既定値)で、`bin/platform/ext` 配下にある | される |
| `DEPENDENCY` | 選択済み extension の `requires-extension` をたどって含まれた | される |
| `NOT_SELECTED` | フォルダには存在するが、設定上は選択されない | されない |
| `UNKNOWN` | `localextensions.xml` の解釈で問題があり、選択されるかを判断できない | 不明 |

- 複数の理由に当てはまる場合は、最初に決まった理由を 1 つだけ記録します。直接指定(`EXPLICIT`)が自動ロードより優先されます。
- `NOT_SELECTED` は「フォルダにはあるが使われていない」という意味で、「宣言したのに見つからない」という意味ではありません。

## `status` の値

| 値 | 意味 |
|---|---|
| `FOUND` | 依存先の `extensioninfo.xml` がスキャンで見つかった |
| `NOT_FOUND` | 依存先の `extensioninfo.xml` が見つからなかった。`dependency_relative_dir` は空になります |

- `source_selection_status` が選択済み(`EXPLICIT` / `AUTOLOAD` / `PLATFORM` / `DEPENDENCY`)で `status` が `NOT_FOUND` の行は、**ビルド失敗の原因候補**です。
- `source_selection_status` が `NOT_SELECTED` の行で `NOT_FOUND` になっていても、その extension は使われないため、通常はビルドに影響しません。

## `cycle_group` について

- `requires-extension` をたどると元に戻ってくる extension の集まり(例: A → B → A)を「循環グループ」とし、グループごとに 1 から番号を付けています。
- 依存元と依存先が**同じ循環グループに属する行**にだけ、そのグループ番号が入ります。それ以外の行は `0` です。
  - 依存元が循環グループに属していても、依存先がそのグループの外であれば `0` になります。
- 自分自身を `requires-extension` している extension も循環として扱います。
- 循環は見つかったすべての定義(選択されていないものも含む)を対象に判定しています。
- 同じ番号の行を集めると、そのグループ内の依存関係(矢印)がすべて分かります。

## 読み方の例

```
"source_extension","source_relative_dir","source_selection_status","dependency_extension","dependency_relative_dir","status","cycle_group"
"shop","bin/custom/shop","EXPLICIT","commerceservices","bin/modules/commerce-services/commerceservices","FOUND","0"
"shop","bin/custom/shop","EXPLICIT","shopaddon","","NOT_FOUND","0"
"alpha","bin/custom/alpha","NOT_SELECTED","beta","bin/custom/beta","FOUND","1"
"beta","bin/custom/beta","NOT_SELECTED","alpha","bin/custom/alpha","FOUND","1"
```

- 1 行目: 選択済みの `shop` は `commerceservices` に依存しており、依存先は見つかっている。
- 2 行目: 選択済みの `shop` は `shopaddon` に依存しているが、`shopaddon` が見つからない → ビルド失敗の原因候補。
- 3〜4 行目: `alpha` と `beta` は互いに依存し合っている(循環グループ 1)。ただし両方とも選択されていないため、使われてはいない。

## よくある使い方

- **ある extension が何に依存しているか**: `source_extension` で絞り込みます。
- **ある extension を誰が必要としているか**: `dependency_extension` で絞り込みます。
- **ビルドで問題になりそうな依存の欠落**: `status` = `NOT_FOUND` かつ `source_selection_status` が `NOT_SELECTED` / `UNKNOWN` 以外で絞り込みます。
- **循環依存の確認**: `cycle_group` が `0` 以外の行を絞り込みます。

## 根拠ドキュメント(SAP Help)

- [Configuration Options in localextensions.xml](https://help.sap.com/docs/SAP_COMMERCE/b490bb4e85bc42a7aa09d513d0bcb18e/cce26d8ef435425fb9e054d91794148c.html)
- [Extension Dependencies](https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/20125f0eca6340dba918bda360e3cdfa/8bbf3a9d86691014aa4189bf3ac0eb88.html)
