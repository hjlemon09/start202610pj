# extension-investigation-total-list

조사 대상 extension마다 **영향 범위**를 한 장의 CSV로 모읍니다. 대상 extension 자신과 그 `requires-extension` 경로(route)에 있는 extension 중에서, 다음 둘 중 하나라도 해당하는 extension을 씁니다.

- **공식 deprecation**: extension-deprecation-by-sap의 결과(deprecation 목록의 `Deprecated Component`와 일치)
- **코드 분석**: accelerator-extension-classifier의 결과에서 라벨이 `ACCELERATOR_UI` 또는 `FRONTEND_CANDIDATE`

```text
extension-dependency-tree-analyzer ──(route-ends.csv, targets.csv)──────────┐
extension-deprecation-by-sap ──(targets.csv, <대상>.csv)───────────────────────────┼──▶ extension-investigation-total-list
accelerator-extension-classifier ──(accelerator-extensions.csv)────────────┘
```

- 세 도구의 결과 CSV만 읽습니다. SAP 폴더는 읽지 않습니다.
- Java 21 표준 라이브러리만 씁니다. 실행 클래스는 이 저장소의 규칙대로 `execute.Execute`입니다.

| 입력 | 쓰는 것 |
|---|---|
| extension-dependency-tree-analyzer `route-ends.csv`(없으면 `dependency-routes.csv`) | 대상 extension의 경로. 같은 extension에 이르는 경로가 여러 개면 가장 짧은 것(같은 길이면 먼저 나온 것). 이름 뒤의 표시 ` (custom)` 등은 뗌 |
| 같은 폴더의 `targets.csv` | 대상 extension의 `relative_path`(폴더 조건과 결과에 씀). 없으면 `dependency-routes.csv`의 `relative_path` |
| 같은 폴더의 `summary.csv` | `inputs_complete=false`, `routes_DEPTH_LIMIT`이 0이 아니면 경고 |
| extension-deprecation-by-sap `targets.csv`와 대상별 리포트(`report_file`) | 대상마다 일치한 deprecation 행(`in_route`가 `FALSE`인 행은 쓰지 않음). 행의 `route` 맨 끝 extension에 붙임 |
| 같은 폴더의 `summary.csv` | `routes_csv`가 위 경로 CSV와 다르면 경고(다른 결과로 만든 것) |
| accelerator-extension-classifier `accelerator-extensions.csv` | extension마다 `accelerator_label`, `reason_codes`. 옆의 `summary.csv`가 `complete=false`면 경고 |

각 입력은 CSV 파일, 결과 폴더, 또는 그 도구의 `reports` 폴더(가장 최근 결과 폴더를 자동 선택)로 지정합니다.

## 실행 순서

1. extension-dependency-tree-analyzer를 실행합니다.
2. extension-deprecation-by-sap을 실행합니다(1.의 결과를 씀). **이 도구에서 볼 대상 extension이 모두 들어가도록**(대상 지정을 비우거나 같은 대상으로) 실행합니다.
3. accelerator-extension-classifier를 실행합니다.
4. 이 도구를 실행합니다.

### 1. 소스 안의 설정값으로 실행 (인자 없음, 이클립스 기본)

`src/execute/Execute.java` 앞부분의 `EDIT HERE` 블록을 고친 다음 인자 없이 실행합니다.

```java
static final String DEPENDENCY_TREE_REPORT = "../extension-dependency-tree-analyzer/reports";
static final String DEPRECATION_REPORT = "../extension-deprecation-by-sap/reports";
static final String ACCELERATOR_REPORT = "../accelerator-extension-classifier/reports";
// 조사 대상 extension의 조건. 1과 2를 둘 다 쓰면 두 조건을 모두 만족하는 extension만 대상
static final String[] TARGET_EXTENSIONS = {      // 1. extension 이름. 비워 두면 이름 조건 없음
        "mmmcore", "mmmstorefront",
};
static final String[] TARGET_SCOPES = {          // 2. 이 폴더 아래의 extension만. 비워 두면 폴더 조건 없음
        "bin/custom",                            //    "bin/custom", "bin/modules", "bin/platform" 중에서 선택
};
static final String OUT_DIR = "reports";
```

- 두 조건을 모두 비워 두면 경로 CSV의 시작 extension 전체가 대상입니다(나온 순서).
- 폴더 조건은 대상 extension의 `relative_path`가 그 폴더 아래인지로 봅니다(앞의 `bin/`은 생략 가능).
- 이름은 대소문자를 무시합니다. 경로 CSV에 없는 이름은 `targets.csv`에 `NOT_IN_TREE`로 나오고 그 이름 자신만 봅니다(종료 코드 1).

```powershell
.\run.cmd
```

### 2. 명령행 인자로 실행

인자를 하나라도 주면 `EDIT HERE` 설정은 **모두 무시**됩니다.

```powershell
.\run.cmd --scope bin/custom
```

```powershell
.\run.cmd mmmcore mmmstorefront
```

| 인자 | 설명 |
|---|---|
| `--dependency-tree-report <csv\|폴더>` | 생략하면 `../extension-dependency-tree-analyzer/reports` |
| `--deprecation-report <csv\|폴더>` | 생략하면 `../extension-deprecation-by-sap/reports` |
| `--accelerator-report <csv\|폴더>` | 생략하면 `../accelerator-extension-classifier/reports` |
| `--scope <폴더>` | `bin/custom`, `bin/modules`, `bin/platform`. 여러 번 줄 수 있음 |
| `--out <폴더>` | 생략하면 `reports` |
| `extension-name ...` | 대상 extension 이름 |

JVM 옵션은 `EXTENSION_INVESTIGATION_TOTAL_LIST_OPTS`로 넘깁니다.

### 종료 코드

| 코드 | 의미 |
|---|---|
| `0` | 정상 |
| `1` | 대상이 경로 CSV에 없음(`NOT_IN_TREE`), 대상이 extension-deprecation-by-sap 결과에 없음(`deprecation_report_status`=`NOT_IN_REPORT`), 또는 실행 오류 |
| `2` | 인자 오류(알 수 없는 폴더 조건 등) |

## 판정

대상 extension마다, 대상 자신(깊이 0)과 경로의 extension을 깊이 순(같은 깊이는 경로 CSV에 먼저 나온 순)으로 보고, 다음과 같이 `impact_source`를 붙입니다.

| `impact_source` | 조건 |
|---|---|
| `BOTH` | 공식 deprecation 행이 있고, 코드 분석 라벨도 `ACCELERATOR_UI`/`FRONTEND_CANDIDATE` |
| `OFFICIAL_DEPRECATION` | 공식 deprecation 행만 있음 |
| `CODE_ANALYSIS` | 코드 분석 라벨만 해당 |

- 둘 다 해당하지 않는 extension은 쓰지 않습니다.
- `ACCELERATOR_UI_DEPENDENT`는 영향 범위에 넣지 않습니다. 그 extension이 요구하는 `ACCELERATOR_UI` extension이 경로에 따로 나오기 때문입니다.
- 한 extension에 공식 deprecation 행이 여러 개면 행마다 한 줄씩 씁니다(코드 분석 열은 반복).
- extension-deprecation-by-sap 리포트의 행인데 그 extension이 경로 CSV의 경로에 없으면(다른 결과로 만든 경우), 리포트의 `route`를 써서 남기고 경고합니다.

## 결과 파일

실행마다 `reports/yyyyMMdd_HHmmss_고유값/` 폴더를 만듭니다. CSV는 UTF-8(BOM), CRLF, 모든 값에 따옴표를 붙입니다.

### `total-list.csv` (본 결과)

| 열 | 내용 |
|---|---|
| `Investigation target extension` | 조사 대상 extension |
| `target_relative_path` | 대상의 폴더(`HYBRIS_HOME` 기준) |
| `impacted_extension` | 영향 범위의 extension(대상 자신일 수 있음) |
| `route` | 대상에서 그 extension까지를 ` > `로 이은 경로. 예: `shop > shopfacades > commerceservices` |
| `depth` | 경로의 단계 수(대상 자신은 `0`) |
| `impact_source` | `BOTH` / `OFFICIAL_DEPRECATION` / `CODE_ANALYSIS` |
| `accelerator_label`, `accelerator_reason_codes` | accelerator-extension-classifier의 라벨과 근거 코드(결과에 없으면 빈 값) |
| `Deprecated Component` … `Mitigation plan` | extension-deprecation-by-sap 리포트의 같은 이름 열(공식 deprecation 행이 없으면 빈 값) |

### `targets.csv`, `summary.csv`

| 파일 | 내용 |
|---|---|
| `targets.csv` | 대상마다 `relative_path`, `status`(`FOUND`/`NOT_IN_TREE`), `deprecation_report_status`(extension-deprecation-by-sap의 `status`, 없으면 `NOT_IN_REPORT`), 경로의 extension 수(자신 제외), 영향 범위의 extension 수와 그 내역(`official_only`, `code_only`, `both`), 코드 분석 결과가 없는 extension(accelerator-extension-classifier 결과에 없거나 `UNDETERMINED`)의 수와 이름 |
| `summary.csv` | 사용한 입력 3개, 대상 조건, 코드 분석 라벨, 대상 수, 영향이 있는 대상 수, `total-list.csv`의 행 수, `complete`, 경고 |

## 한계

- 영향 범위는 `requires-extension` 경로로만 정합니다. `level30`보다 깊은 extension(`DEPTH_LIMIT`)은 보지 않습니다(`summary.csv`에 경고).
- 코드 분석 결과가 없는 extension은 영향이 없는 것처럼 보입니다. `targets.csv`의 `unclassified_extensions`를 확인하세요.
- 공식 deprecation은 extension 이름과의 완전 일치(extension-deprecation-by-sap의 규칙)만 반영합니다.

## 테스트

```powershell
.\test.cmd
```

임시 폴더에 세 도구의 가짜 결과를 만들어 확인합니다: 폴더 조건(`bin/` 생략 포함), 이름 조건, 둘 다 쓸 때, `BOTH`/`OFFICIAL_DEPRECATION`/`CODE_ANALYSIS`, 공식 행이 여러 개인 경우, 깊이와 경로 순서, 가장 짧은 경로, 코드 분석 결과가 없는 extension, `NOT_IN_TREE`, extension-deprecation-by-sap에 없는 대상, 다른 경로 결과에 대한 경고, 잘못된 폴더 조건.
