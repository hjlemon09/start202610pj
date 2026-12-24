# custom-extension-deprecation-list

`bin/custom` 안의 모든 extension을 한 장의 CSV로 만들고, extension마다 deprecated extension의 영향을 받는지(`is-deprecated-effected`)를 표시합니다.

```text
extension-deprecation-by-sap ──(agg_extension_result.csv)──▶ custom-extension-deprecation-list
```

- extension-deprecation-by-sap의 결과 CSV만 읽습니다. SAP 폴더는 읽지 않습니다.
- Java 21 표준 라이브러리만 씁니다. 실행 클래스는 이 저장소의 규칙대로 `execute.Execute`입니다.

## 처리 내용

1. `agg_extension_result.csv`에서 다음을 **모두** 만족하는 행만 추출합니다.
   - `investigation_target_relative_path`(조사 대상 extension의 폴더)가 `bin/custom/`으로 시작(대소문자와 `\`, `/`의 차이는 무시. `bin/customtools`처럼 이름만 비슷한 폴더는 제외)
   - `in_route`가 `TRUE`
   - `investigation_target_extension_status`(조사 대상 extension의 상태)가 `ACTIVE`로 시작
   - `Reason for deprecation`이 다음 문장과 같음(대소문자와 공백, 줄바꿈의 차이는 무시. 뒤에 다른 문장이 더 있으면 다른 이유로 봄)
     > The deprecation of the Accelerator UI and older OCC template extensions is aligned with the SAP Commerce Cloud vision to provide a modern and headless commerce experience.
2. `agg_extension_result.csv`의 `Investigation target extension` 중 `investigation_target_relative_path`가 `bin/custom/`으로 시작하는 extension을 모두, 중복 없이 가져와(1.의 다른 조건과는 관계없음), 1.의 결과와 합쳐 열을 만듭니다.
3. 결과를 CSV로 출력합니다.

## 실행

먼저 extension-analyzer → extension-dependency-tree-analyzer → extension-deprecation-by-sap 순서로 실행합니다. `agg_extension_result.csv`에 `investigation_target_relative_path`, `investigation_target_extension_status` 열이 없으면(열을 추가하기 전 버전의 결과) 오류가 나므로, extension-deprecation-by-sap을 다시 실행합니다. **`bin/custom`의 extension이 모두 조사 대상에 들어가도록** 뒤의 두 도구는 대상을 비우거나 `bin/custom` 전체로 지정합니다(extension-deprecation-by-sap은 비움).

### 1. 소스 안의 설정값으로 실행 (인자 없음, 이클립스 기본)

필요하면 `src/execute/Execute.java` 앞부분의 `EDIT HERE` 블록을 고친 다음 인자 없이 실행합니다. 기본값은 extension-deprecation-by-sap의 `reports` 폴더에서 가장 최근 결과를 자동으로 고릅니다.

```powershell
.\run.cmd
```

### 2. 명령행 인자로 실행

인자를 하나라도 주면 `EDIT HERE`의 경로 설정은 무시됩니다. 추출할 이유(`REASON`)는 항상 `EDIT HERE`의 값을 씁니다.

| 인자 | 설명 |
|---|---|
| `--deprecation-report <csv\|폴더>` | `agg_extension_result.csv`, 결과 폴더, 또는 `reports` 폴더. 생략하면 `../extension-deprecation-by-sap/reports` |
| `--out <폴더>` | 생략하면 `reports` |

JVM 옵션은 `CUSTOM_EXTENSION_DEPRECATION_LIST_OPTS`로 넘깁니다.

### 종료 코드

| 코드 | 의미 |
|---|---|
| `0` | 정상 |
| `1` | extension-deprecation-by-sap이 이름을 지정한 대상만 조사했거나, `bin/custom` 안의 조사 대상이 없음(CSV는 출력함), 또는 실행 오류(입력이 없음, 열이 없음 등) |
| `2` | 인자 오류 |

## 결과 파일

실행마다 `reports/yyyyMMdd_HHmmss_고유값/` 폴더에 만듭니다. CSV는 UTF-8(BOM), CRLF, 모든 값에 따옴표를 붙입니다.

### `custom-extensions.csv` (본 결과)

| 열 | 내용 |
|---|---|
| `extension` | `bin/custom` 안의 조사 대상 extension 이름(`agg_extension_result.csv`에 나온 순서) |
| `is-deprecated-effected` | 위 1.에서 추출한 행의 `Investigation target extension`에 있으면 `TRUE`, 없으면 `FALSE` |

### 확인용 파일

| 파일 | 내용 |
|---|---|
| `filtered-deprecations.csv` | 위 1.에서 추출한 행(열은 `agg_extension_result.csv`와 같음. `bin/custom` 안의 조사 대상만). `is-deprecated-effected`가 `TRUE`인 근거를 볼 때 씀 |
| `summary.csv` | 사용한 입력, 추출 조건, 건수(`active`는 활성 extension, `investigation_needed`는 활성이면서 `is-deprecated-effected`가 `TRUE`인 extension의 수. 추출 조건에 활성이 들어 있으므로 `deprecated_effected`와 항상 같음), `complete`, 경고. `other_reason`은 `investigation_target_relative_path`, `in_route`, `investigation_target_extension_status`의 조건은 만족하지만 이유가 달라서 제외한 행의 이유와 행 수 |

## 주의점

- `custom-extensions.csv`에는 비활성(`investigation_target_extension_status`가 `INACTIVE`) extension도 들어가지만, deprecated extension에 의존하더라도 `is-deprecated-effected`는 항상 `FALSE`입니다. 활성 여부는 `agg_extension_result.csv`의 `investigation_target_extension_status`에서 확인합니다.
- `investigation_target_extension_status`가 `UNKNOWN`(판단할 수 없음)인 extension도 추출 조건에 맞지 않으므로 `FALSE`입니다. 영향이 없다는 뜻은 아니므로 이름을 경고로 알립니다.
- **조사 대상이 아니었던 extension은 `custom-extensions.csv`에 나오지 않습니다.** extension-deprecation-by-sap에서 이름을 지정했으면 경고하지만, extension-dependency-tree-analyzer의 대상을 좁혀서 빠진 extension은 이 도구가 알 수 없습니다.
- extension-analyzer의 결과가 불완전한지는 이 도구가 확인하지 않습니다. extension-deprecation-by-sap의 `summary.csv`에 있는 경고를 확인합니다.
- `Deprecated Component`의 상태(`extension_status`)는 보지 않습니다.
- extension 이름은 대소문자를 무시하고 비교합니다.

## 테스트

```powershell
.\test.cmd
```
