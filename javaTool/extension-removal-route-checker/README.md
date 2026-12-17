# extension-removal-route-checker

SAP가 삭제 대상으로 발표한 extension 목록(사용자가 주는 CSV)을 바탕으로, **extension-dependency-tree-analyzer의 의존 경로에 삭제 대상 extension이 들어 있는지** 판정합니다. 들어 있는 경로에는 `Removal Warning`을 표시합니다.

```text
extension-analyzer ──▶ extension-dependency-tree-analyzer ──(dependency-routes.csv)──┐
삭제 대상 extension 목록 CSV(사용자 입력) ─────────────────────────────────────────────┴──▶ extension-removal-route-checker
```

- 경로 CSV와 목록 CSV만 읽습니다. SAP 폴더를 새로 분석하지 않습니다.
- Java 21 표준 라이브러리만 씁니다. 실행 클래스는 이 저장소의 규칙대로 `execute.Execute`입니다.

## 입력

### 삭제 대상 extension 목록 (사용자 입력)

| 형식 | 설정 |
|---|---|
| 헤더 있음(기본) | `REMOVAL_COLUMN`(기본 `extension`, 대소문자 무시)의 열을 extension 이름으로 읽습니다. 다른 열(삭제 시기, 대체 수단 등)은 `removal_info`에 `열 이름=값; …`으로 옮겨 적습니다. |
| 헤더 없음 | `REMOVAL_LIST_HAS_HEADER = false`(명령행은 `--no-header`). 각 행의 첫 열을 extension 이름으로 읽습니다. |

- 인코딩은 UTF-8(BOM 유무 무관)로 읽고, UTF-8이 아니면 MS932(Excel에서 저장한 Shift_JIS)로 읽습니다.
- 빈 행은 건너뜁니다. 같은 이름이 여러 번 나오면 첫 행을 쓰고 경고합니다.
- 이름은 대소문자를 무시하고 비교합니다.
- 기본 위치는 이 폴더의 `input/removal-extensions.csv`입니다. `input/`은 git에 올리지 않습니다(`.gitignore`).

### 의존 경로

extension-dependency-tree-analyzer의 `dependency-routes.csv`. CSV 파일, 결과 폴더, 또는 그 `reports` 폴더(가장 최근 결과 폴더를 자동 선택)로 지정합니다. 옆의 `summary.csv`가 `complete=false`이면 경고합니다.

## 판정 방법

경로 한 행에서 **시작 extension(`extension` 열)과 `level1` … `level30`** 중 하나라도 삭제 대상 목록에 있으면 그 경로는 `Removal Warning`입니다.

- extension-dependency-tree-analyzer가 이름 뒤에 붙인 표시(`mmmcore (custom)`, `oldext (standard, deprecated)`)는 떼고 비교합니다. 결과 CSV에는 경로 CSV에 있던 값(표시 포함) 그대로 나옵니다.
- 시작 extension 자신이 삭제 대상인 경우도 `Removal Warning`입니다(`removal_positions`에 `extension:이름`).
- 경로가 `DEPTH_LIMIT`(30계층에서 잘림)로 끝나면 그 아래는 확인하지 못합니다. 그런 경로 중 `Removal Warning`이 아닌 것의 수를 `depth_limit_routes_without_warning`에 적고 경고합니다.

## 실행

### 1. 소스 안의 설정값으로 실행 (인자 없음, 이클립스 기본)

`src/execute/Execute.java` 앞부분의 `EDIT HERE` 블록을 고친 다음 인자 없이 실행합니다.

```java
static final String REMOVAL_LIST = "input/removal-extensions.csv";   // 삭제 대상 extension 목록 CSV
static final boolean REMOVAL_LIST_HAS_HEADER = true;                 // false: 헤더 없이 첫 열이 이름
static final String REMOVAL_COLUMN = "extension";                    // 헤더가 있을 때 이름이 든 열
static final String ROUTE_REPORT = "../extension-dependency-tree-analyzer/reports";
static final String OUT_DIR = "reports";
```

```powershell
.\run.cmd
```

### 2. 명령행 인자로 실행

인자를 하나라도 주면 `EDIT HERE` 설정은 **모두 무시**됩니다.

```powershell
.\run.cmd --removal-list C:\work\removal-2028.csv --removal-column "Extension Name"
```

| 인자 | 설명 |
|---|---|
| `--removal-list <csv>` | 필수. 삭제 대상 extension 목록 |
| `--removal-column <이름>` | 이름이 든 열. 생략하면 `extension` |
| `--no-header` | 목록에 헤더가 없음(첫 열이 이름) |
| `--route-report <csv\|폴더>` | 생략하면 `../extension-dependency-tree-analyzer/reports` |
| `--out <폴더>` | 생략하면 `reports` |

메모리 등 JVM 옵션은 `EXTENSION_REMOVAL_ROUTE_CHECKER_OPTS`로 넘깁니다.

### 종료 코드

| 코드 | 의미 |
|---|---|
| `0` | 정상(`Removal Warning`이 있어도 0) |
| `1` | 경로 결과가 불완전(`complete=false`), 또는 실행 오류(목록이나 열을 찾지 못함 등) |
| `2` | 인자 오류 |

## 결과 파일

실행마다 `reports/yyyyMMdd_HHmmss_고유값/` 폴더에 만듭니다. CSV는 UTF-8(BOM), CRLF, 모든 값에 따옴표를 붙입니다.

### `route-removal-check.csv` (경로별 판정)

`dependency-routes.csv`의 모든 행과 열을 그대로 두고, 끝에 다음 열을 붙입니다. `removal_warning`으로 필터하면 경고 경로만 볼 수 있습니다.

| 열 | 내용 |
|---|---|
| `removal_warning` | `Removal Warning` 또는 빈 값 |
| `removal_extensions` | 경로에 있는 삭제 대상 extension(경로 순서, `;` 구분) |
| `removal_positions` | 위치와 이름(`extension:이름`, `level3:이름`, `;` 구분) |
| `first_removal_level` | 처음 나온 위치. 시작 extension이면 `0`, `level3`이면 `3`. 없으면 빈 값 |

### `extension-removal-summary.csv` (시작 extension별)

| 열 | 내용 |
|---|---|
| `extension_no` | 시작 extension의 번호(`dependency-routes.csv`의 `extension_no` 그대로. 그 열이 없는 예전 결과면 빈 값) |
| `extension`, `relative_path`, `absolute_path` | 시작 extension |
| `removal_warning` | 경고 경로가 하나라도 있으면 `Removal Warning` |
| `start_is_removal_extension` | 시작 extension 자신이 삭제 대상인지 |
| `route_count`, `warning_route_count` | 경로 수, 그중 경고 경로 수 |
| `removal_extensions` | 경로에서 나온 삭제 대상 extension 전체(`;` 구분) |
| `depth_limit_routes_without_warning` | 30계층에서 잘려서 그 아래를 확인하지 못한 경로 중 경고가 아닌 것의 수 |

### `removal-extensions.csv` (삭제 대상 extension별)

목록 순서로 한 행씩.

| 열 | 내용 |
|---|---|
| `extension_no` | 이 삭제 대상 extension 자신이 시작 extension으로 나올 때 그 번호(`dependency-routes.csv`의 `extension_no`). 시작 extension이 아니면 빈 값 |
| `removal_extension`, `removal_info` | 목록의 이름과 다른 열의 값 |
| `in_routes`, `route_count` | 경로에 나오는지, 나오는 경로 수 |
| `is_start_extension` | 시작 extension으로 나오는지 |
| `min_level` | 가장 얕은 위치(`0`은 시작 extension) |
| `dependent_start_count`, `dependent_start_extensions` | 이 extension에 (간접으로라도) 의존하는 시작 extension |
| `dependent_start_extension_nos` | 위 시작 extension들의 번호(같은 순서, `;` 구분) |

### `summary.csv`

사용한 목록(인코딩, 이름 수), 경로 CSV, 경로 수, 경고 경로 수, 시작 extension 수와 그중 경고가 있는 수, 경로에 나온/나오지 않은 삭제 대상 수, 확인하지 못한 `DEPTH_LIMIT` 경로 수, `complete`, 경고.

## 한계

- extension-dependency-tree-analyzer가 출력한 경로만 봅니다. 그 도구의 대상 조건(이름, 폴더)으로 빠진 시작 extension은 판정하지 않습니다.
- 30계층 아래는 확인하지 못합니다(위 `depth_limit_routes_without_warning`).
- `requires-extension` 의존만 봅니다. 코드에서 삭제 대상 extension의 클래스를 쓰는지는 보지 않습니다.

## 테스트

```powershell
.\test.cmd
```

임시 폴더에 가짜 `dependency-routes.csv`와 목록을 만들어 확인합니다: 헤더가 있는 목록(열 이름 대소문자 무시, 다른 열 보존, 중복), 헤더 없는 MS932 목록, 최신 결과 폴더 선택, 경로별 `Removal Warning`(시작 extension, level), 원래 열 보존, 시작 extension별·삭제 대상별 요약, 확인하지 못한 `DEPTH_LIMIT` 경로, 오류(열 없음, 목록 없음, 불완전한 경로 결과).

## 소스 구조

```text
src/execute/
└── Execute.java                    실행 클래스: EDIT HERE 설정, 인자 처리, 콘솔 요약
src/com/sapcommerce/removal/
├── RemovalRouteChecker.java        목록 읽기, 경로 판정, 결과 CSV 출력
├── ReportLocator.java              입력 CSV 찾기(최신 결과 폴더 선택), summary.csv 읽기
└── Csv.java                        CSV 읽기(스트리밍)/쓰기
test/com/sapcommerce/removal/
└── RemovalRouteCheckerTest.java    JUnit 없이 실행하는 테스트
```
