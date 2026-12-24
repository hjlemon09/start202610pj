# deprecated_related_extensions

`bin/custom` 안의 모든 extension을 한 장의 CSV로 만들고, extension마다 deprecated extension의 영향을 받는지(`is-deprecated-effected`)를 표시합니다.

```text
extension-deprecation-by-sap ──(agg_extension_result.csv)──┐
extension-analyzer ──(extension-activation.csv)────────────┴──▶ deprecated_related_extensions
```

- 두 도구의 결과 CSV만 읽습니다. SAP 폴더는 읽지 않습니다.
- Java 21 표준 라이브러리만 씁니다. 실행 클래스는 이 저장소의 규칙대로 `execute.Execute`입니다.

## 처리 내용

1. `agg_extension_result.csv`에서 다음을 **모두** 만족하는 행만 추출합니다.
   - `investigation_target_relative_path`(조사 대상 extension의 폴더)가 `bin/custom/`으로 시작(대소문자와 `\`, `/`의 차이는 무시. `bin/customtools`처럼 이름만 비슷한 폴더는 제외)
   - `in_route`가 `TRUE`
   - `investigation_target_extension_status`(조사 대상 extension의 상태)가 `ACTIVE`로 시작
   - `Reason for deprecation`이 다음 문장과 같음(대소문자와 공백, 줄바꿈의 차이는 무시. 뒤에 다른 문장이 더 있으면 다른 이유로 봄)
     > The deprecation of the Accelerator UI and older OCC template extensions is aligned with the SAP Commerce Cloud vision to provide a modern and headless commerce experience.
2. `extension-activation.csv`에서 `relative_dir`이 `bin/custom/` 아래인 extension을 모두 가져와(전체 목록), extension마다 `is-deprecated-effected`의 값을 정합니다.

   | 값 | 조건 |
   |---|---|
   | `TRUE` | 1.에서 추출된 행의 조사 대상 |
   | `(Not activated)` | `selection_status`가 `NOT_SELECTED` |
   | `FALSE` | `selection_status`가 `NOT_SELECTED`가 아니고, 1.에서 추출되지 않음 |

3. 결과를 CSV로 출력합니다.

`extensions.csv`가 아니라 `extension-activation.csv`를 쓰는 이유는, `extensions.csv`에는 선택된 extension만 있고 `NOT_SELECTED`인 extension이 없기 때문입니다.

## 실행

먼저 extension-analyzer → extension-dependency-tree-analyzer → extension-deprecation-by-sap 순서로 실행합니다. `agg_extension_result.csv`에 `investigation_target_relative_path`, `investigation_target_extension_status` 열이 없으면(열을 추가하기 전 버전의 결과) 오류가 나므로, extension-deprecation-by-sap을 다시 실행합니다. **`bin/custom`의 extension이 모두 조사 대상에 들어가도록** 뒤의 두 도구는 대상을 비우거나 `bin/custom` 전체로 지정합니다.

### 1. 소스 안의 설정값으로 실행 (인자 없음, 이클립스 기본)

필요하면 `src/execute/Execute.java` 앞부분의 `EDIT HERE` 블록을 고친 다음 인자 없이 실행합니다. 기본값은 두 도구의 `reports` 폴더에서 가장 최근 결과를 자동으로 고릅니다.

```powershell
.\run.cmd
```

### 2. 명령행 인자로 실행

인자를 하나라도 주면 `EDIT HERE`의 경로 설정은 무시됩니다. 추출할 이유(`REASON`)는 항상 `EDIT HERE`의 값을 씁니다.

| 인자 | 설명 |
|---|---|
| `--deprecation-report <csv\|폴더>` | `agg_extension_result.csv`, 결과 폴더, 또는 `reports` 폴더. 생략하면 `../extension-deprecation-by-sap/reports` |
| `--extension-report <csv\|폴더>` | `extension-activation.csv`, 결과 폴더, 또는 `reports` 폴더. 생략하면 `../extension-analyzer/reports` |
| `--out <폴더>` | 생략하면 `reports` |

JVM 옵션은 `DEPRECATED_RELATED_EXTENSIONS_OPTS`로 넘깁니다.

### 종료 코드

| 코드 | 의미 |
|---|---|
| `0` | 정상 |
| `1` | 활성 extension 중 `agg_extension_result.csv`에 조사 대상으로 없는 것이 있음(CSV는 출력함), 또는 실행 오류(입력이 없음, 열이 없음 등) |
| `2` | 인자 오류 |

## 결과 파일

실행마다 `reports/yyyyMMdd_HHmmss_고유값/` 폴더에 만듭니다. CSV는 UTF-8(BOM), CRLF, 모든 값에 따옴표를 붙입니다.

### `deprecated_related_extensions.csv` (본 결과)

| 열 | 내용 |
|---|---|
| `extension` | `bin/custom` 안의 extension 이름 |
| `is-deprecated-effected` | `TRUE`, `FALSE`, `(Not activated)` 중 하나(위 2.) |

### 확인용 파일

| 파일 | 내용 |
|---|---|
| `filtered-deprecations.csv` | 위 1.에서 추출한 행(열은 `agg_extension_result.csv`와 같음. `bin/custom` 안의 조사 대상만). `is-deprecated-effected`가 `TRUE`인 근거를 볼 때 씀 |
| `summary.csv` | 사용한 입력, 추출 조건, 건수(`active`는 활성 extension, `investigation_needed`는 활성이면서 `is-deprecated-effected`가 `TRUE`인 extension의 수), `complete`, 경고. `other_reason`은 `investigation_target_relative_path`, `in_route`, `investigation_target_extension_status`의 조건은 만족하지만 이유가 달라서 제외한 행의 이유와 행 수 |

## 주의점

- `deprecated_related_extensions.csv`에는 비활성(`selection_status`가 `NOT_SELECTED`) extension도 들어가며, `is-deprecated-effected`는 `(Not activated)`입니다. deprecated extension에 의존하는지는 나타내지 않습니다.
- `selection_status`가 `UNKNOWN`(판단할 수 없음)인 extension은 1.의 조건에 맞지 않으므로 `FALSE`가 됩니다. 영향이 없다는 뜻은 아니므로 이름을 경고로 알립니다.
- `agg_extension_result.csv`에 조사 대상으로 없는 활성 extension의 `is-deprecated-effected`도 `FALSE`가 됩니다. 이때의 `FALSE`는 영향이 없다는 뜻이 아니라 **조사하지 않았다**는 뜻이므로, 이름을 경고로 알립니다.
- extension-deprecation-by-sap이 다른 extension-analyzer 결과로 만들어졌으면 경고합니다. 이때 1.에서 추출되었는데 `selection_status`가 `NOT_SELECTED`인 extension은 `TRUE`로 쓰고 이름을 경고로 알립니다.
- `Deprecated Component`의 상태(`extension_status`)는 보지 않습니다.
- extension 이름은 대소문자를 무시하고 비교합니다. 같은 이름의 extension이 여러 폴더에 있으면 extension-analyzer가 사용하는 정의 하나만 봅니다.

## 테스트

```powershell
.\test.cmd
```
