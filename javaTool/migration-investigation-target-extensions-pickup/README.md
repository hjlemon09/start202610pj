# migration-investigation-target-extensions-pickup

`bin/custom` 안의 extension마다 이행을 위한 검토가 필요한지(`is-investigation-needed`)와 이행 방법(`migration-method`)을 정해 CSV로 출력합니다.

```text
deprecated_related_extensions ──(deprecated_related_extensions.csv)──┐
storefront-related-extensions ──(storefront_related_extensions.csv)──┴──▶ migration-investigation-target-extensions-pickup
```

- 두 도구의 결과 CSV만 읽습니다. SAP 폴더는 읽지 않습니다.
- Java 21 표준 라이브러리만 씁니다. 실행 클래스는 이 저장소의 규칙대로 `execute.Execute`입니다.

## 처리 내용

두 CSV를 `extension` 이름으로 합치고(대소문자 무시), 두 값의 조합으로 판단합니다.

| `is-deprecated-effected` | `is-storefront-related` | `is-investigation-needed` | `migration-method` |
|---|---|---|---|
| `TRUE` | `TRUE` | `TRUE` | SAP公式ドキュメントに代替可能なextensionに関する記述があるかを調査し、ない場合は個別検討が必要。(ファイル 1.1.9.deprecated_related_extensions_how_to_migrate_ja.md)<br>storefrontで使用するリソースをリストアップして調査する必要あり。 |
| `TRUE` | `FALSE` | `TRUE` | 移行目的であるヘッドレス化とは関係のないextensionと判定。<br>例外的に、SAPで削除日が決まった場合は移行検討が必要。 |
| `FALSE` | `TRUE` | `TRUE` | storefrontで使用するリソースをリストアップして調査する必要あり。 |
| `FALSE` | `FALSE` | `FALSE` | 移行検討不要(そのまま移行) |
| 하나라도 비활성(`(Not activated)`, `(Not Active)`) | | `(Not Active)` | なし |
| 한쪽 CSV에 없거나, 위에 없는 값 | | 비움(판단하지 않음) | 비움 |

`migration-method`의 문장은 `src/execute/Execute.java`의 `EDIT HERE` 블록에 있는 `METHOD_...`에서 고칩니다.

## 실행

먼저 deprecated_related_extensions와 storefront-related-extensions를 **같은 extension-analyzer 결과로** 실행합니다.

### 1. 소스 안의 설정값으로 실행 (인자 없음, 이클립스 기본)

기본값은 두 도구의 `reports` 폴더에서 가장 최근 결과를 자동으로 고릅니다. 필요하면 `EDIT HERE` 블록을 고칩니다.

```powershell
.\run.cmd
```

### 2. 명령행 인자로 실행

인자를 하나라도 주면 `EDIT HERE`의 경로 설정은 무시됩니다. `METHOD_...`는 항상 `EDIT HERE`의 값을 씁니다.

| 인자 | 설명 |
|---|---|
| `--deprecated-report <csv\|폴더>` | `deprecated_related_extensions.csv`, 결과 폴더, 또는 `reports` 폴더. 생략하면 `../deprecated_related_extensions/reports` |
| `--storefront-report <csv\|폴더>` | `storefront_related_extensions.csv`, 결과 폴더, 또는 `reports` 폴더. 생략하면 `../storefront-related-extensions/reports` |
| `--out <폴더>` | 생략하면 `reports` |

JVM 옵션은 `MIGRATION_INVESTIGATION_TARGET_EXTENSIONS_PICKUP_OPTS`로 넘깁니다.

### 종료 코드

| 코드 | 의미 |
|---|---|
| `0` | 정상 |
| `1` | 결과를 그대로 믿을 수 없음(`complete=false`. CSV는 출력함), 또는 실행 오류(입력이 없음, 열이 없음 등) |
| `2` | 인자 오류 |

## 결과 파일

실행마다 `reports/yyyyMMdd_HHmmss_고유값/` 폴더에 만듭니다. CSV는 UTF-8(BOM), CRLF, 모든 값에 따옴표를 붙입니다.

### `investigation_target_extensions.csv` (본 결과)

extension 하나가 한 행이고, 순서는 `deprecated_related_extensions.csv`와 같습니다.

| 열 | 내용 |
|---|---|
| `extension` | extension 이름 |
| `is-deprecated-effected` | `deprecated_related_extensions.csv`의 값 그대로 |
| `is-storefront-related` | `storefront_related_extensions.csv`의 값 그대로 |
| `is-investigation-needed` | `TRUE`, `FALSE`, `(Not Active)`, 또는 비움 |
| `migration-method` | 이행 방법. `is-deprecated-effected`가 `TRUE`이면 셀 안에서 줄을 바꿔 두 줄로 씀 |

### `summary.csv`

사용한 입력, 건수, `complete`, 경고. `complete`가 `false`가 되는 경우:

- 판단하지 않은 extension이 있음(한쪽 CSV에 없음, 알 수 없는 값)
- 한쪽 CSV에서만 비활성인 extension이 있음
- 입력으로 쓴 결과의 `summary.csv`가 `complete=false`임. 이때 입력의 `FALSE`는 조사하지 못했다는 뜻일 수 있음

두 입력이 서로 다른 extension-analyzer 결과로 만들어졌으면 경고합니다.

## 테스트

```powershell
.\test.cmd
```
