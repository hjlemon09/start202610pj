# storefront-related-extensions

storefront와 직접 또는 간접적으로 의존관계에 있는 extension을 두 방향으로 뽑아 CSV로 출력하고, `bin/custom` 안의 모든 extension에 대해 storefront와 관련이 있는지(`is-storefront-related`)를 표시합니다.

```text
extension-dependency-tree-analyzer ──(all-routes.csv)──┐
extension-analyzer ──(extension-activation.csv)────────┴──▶ storefront-related-extensions
```

- 두 도구의 결과 CSV만 읽습니다. SAP 폴더는 읽지 않습니다.
- Java 21 표준 라이브러리만 씁니다. 실행 클래스는 이 저장소의 규칙대로 `execute.Execute`입니다.

## 처리 내용

**storefront**는 이름이 `storefront`로 끝나는 extension입니다(`xxxstorefront`. 대소문자 무시). `xxxstorefrontcommons`처럼 이름 중간에 들어 있는 것은 storefront로 보지 않습니다.

| 결과 파일 | 추출 대상 |
|---|---|
| `dependent_on_storefront.csv` | storefront**에 의존하는** extension. `route_start`가 storefront가 아니고, 활성이고, 경로(`route`)에 storefront가 나오는 `route_start` |
| `storefront dependencies.csv` | storefront**가 의존하는** extension. `route_start`가 storefront인 경로에 나오는 모든 extension 중 폴더가 `bin/custom/` 아래인 것 |

이어서 `extension-activation.csv`에서 `relative_dir`이 `bin/custom/` 아래인 extension을 모두 가져와, 위에서부터 차례로 판단한 `is-storefront-related`의 값을 `storefront_related_extensions.csv`에 씁니다.

| 값 | 조건 |
|---|---|
| `(Not Active)` | `selection_status`가 `NOT_SELECTED`(위의 두 파일에 추출되었더라도) |
| `TRUE` | 위의 두 파일 중 하나에라도 추출됨 |
| `FALSE` | 그 밖 |

- 활성은 `selection_status`가 `EXPLICIT`, `AUTOLOAD`, `PLATFORM`, `DEPENDENCY` 중 하나인 것입니다.
- 폴더와 활성 여부는 `extension-activation.csv`의 `relative_dir`, `selection_status`로 봅니다.
- `dependent_on_storefront.csv`에는 폴더 조건이 없습니다. `bin/custom` 밖의 extension도 나오므로, 필요하면 `relative_path`로 필터링합니다.
- `storefront dependencies.csv`에는 활성 조건이 없습니다. 활성이 아닌 storefront의 경로도 봅니다.
- `storefront dependencies.csv`에는 **storefront 자신도** 들어갑니다(경로의 시작점이므로). 제외하려면 `is_storefront`가 `FALSE`인 것만 봅니다.

## 실행

먼저 extension-analyzer → extension-dependency-tree-analyzer 순서로 실행합니다. extension-dependency-tree-analyzer는 **대상 조건을 모두 비우고** 실행합니다(`TARGET_EXTENSIONS`, `TARGET_SCOPES`는 비움, `ONLY_ACTIVE_EXTENSIONS = false`. 기본값).

### 1. 소스 안의 설정값으로 실행 (인자 없음, 이클립스 기본)

기본값은 두 도구의 `reports` 폴더에서 가장 최근 결과를 자동으로 고릅니다. 필요하면 `src/execute/Execute.java` 앞부분의 `EDIT HERE` 블록을 고칩니다.

```powershell
.\run.cmd
```

### 2. 명령행 인자로 실행

인자를 하나라도 주면 `EDIT HERE` 설정은 모두 무시됩니다.

| 인자 | 설명 |
|---|---|
| `--tree-report <csv\|폴더>` | `all-routes.csv`, 결과 폴더, 또는 `reports` 폴더. 생략하면 `../extension-dependency-tree-analyzer/reports` |
| `--extension-report <csv\|폴더>` | `extension-activation.csv`, 결과 폴더, 또는 `reports` 폴더. 생략하면 `../extension-analyzer/reports` |
| `--out <폴더>` | 생략하면 `reports` |

JVM 옵션은 `STOREFRONT_RELATED_EXTENSIONS_OPTS`로 넘깁니다.

### 종료 코드

| 코드 | 의미 |
|---|---|
| `0` | 정상 |
| `1` | 결과에 빠진 extension이 있을 수 있음(`complete=false`. CSV는 출력함), 또는 실행 오류(입력이 없음, 열이 없음 등) |
| `2` | 인자 오류 |

## 결과 파일

실행마다 `reports/yyyyMMdd_HHmmss_고유값/` 폴더에 만듭니다. CSV는 UTF-8(BOM), CRLF, 모든 값에 따옴표를 붙입니다. extension 하나가 한 행이고, 순서는 `extension-activation.csv`와 같습니다.

### `storefront_related_extensions.csv` (본 결과)

| 열 | 내용 |
|---|---|
| `extension` | `bin/custom` 안의 extension 이름 |
| `is-storefront-related` | `TRUE`, `FALSE`, `(Not Active)` 중 하나 |

### `dependent_on_storefront.csv`

| 열 | 내용 |
|---|---|
| `extension` | storefront에 의존하는 extension |
| `relative_path` | 그 extension의 폴더(`HYBRIS_HOME` 기준) |
| `selection_status` | 그 extension의 선택 상태 |
| `storefronts` | 의존하는 storefront. 여러 개면 `;`로 이음 |
| `shortest_route` | 그 extension부터 storefront까지의 가장 짧은 경로. 예: `shopaddon > shopstorefront` |

### `storefront dependencies.csv`

| 열 | 내용 |
|---|---|
| `extension`, `relative_path`, `selection_status` | storefront의 경로에 나오는 `bin/custom/` 아래의 extension과 그 폴더, 선택 상태 |
| `is_storefront` | 그 extension이 storefront이면 `TRUE`, 아니면 `FALSE` |
| `storefronts` | 그 extension이 경로에 나오는 storefront(`route_start`). 여러 개면 `;`로 이음 |
| `shortest_route` | storefront부터 그 extension까지의 가장 짧은 경로. storefront 자신이면 자기 이름만 |

### `summary.csv`

사용한 입력, 건수, `complete`, storefront로 판단한 extension(`이름 [selection_status] 폴더`), 경고. **storefront로 판단한 extension이 맞는지 여기서 확인합니다.**

`complete`가 `false`가 되는 경우:

- 활성 extension 또는 storefront 중 `all-routes.csv`에 시작점으로 없는 것이 있음(extension-dependency-tree-analyzer를 조건을 붙여 실행한 경우 등)
- `DEPTH_LIMIT`으로 끊긴 경로가 있음(30계층보다 깊은 곳은 보지 못함)

## 주의점

- `requires-extension` 의존만 봅니다. AddOn 설치 관계 등은 보지 않습니다.
- `selection_status`가 `UNKNOWN`(판단할 수 없음)인 extension은 활성으로 보지 않고, 이름을 경고로 알립니다. storefront에 의존하더라도 `dependent_on_storefront.csv`에 나오지 않으므로, storefront의 경로에 나오지 않으면 `is-storefront-related`는 `FALSE`입니다.
- `complete=false`이면 `is-storefront-related`의 `FALSE`는 관련이 없다는 뜻이 아니라 조사하지 못했다는 뜻일 수 있습니다.
- storefront의 경로에 나오지만 `extension-activation.csv`에 없는 extension(찾지 못한 의존 등)은 폴더를 알 수 없어 `storefront dependencies.csv`에 넣지 않고, 이름을 경고로 알립니다.
- extension-dependency-tree-analyzer가 다른 extension-analyzer 결과로 만들어졌으면 경고합니다.

## 테스트

```powershell
.\test.cmd
```
