# java-ancestor-group-analyzer

java-ancestor-analyzer의 결과(`java-ancestors.csv`)를 입력으로, **extension 하나** 안의 `.java` 파일을 다음 세 단계로 그룹화하고 그룹별 파일 수를 CSV로 출력합니다.

1. **name**: 파일 이름의 마지막 카멜케이스 단어(`AaaBbbController` → `Controller`)
2. **ra(root ancestor)**: 최종 부모
3. **rt(route)**: 최종 부모까지의 경로(chain에서 자기 자신을 뺀 것)

```text
extension-resource-analyzer ──▶ java-ancestor-analyzer ──(java-ancestors.csv)──▶ java-ancestor-group-analyzer
```

- Java 21 표준 라이브러리만 씁니다. 실행 클래스는 이 저장소의 규칙대로 `execute.Execute`입니다.

## 그룹화 방식

### 1. name 그룹

`file_path`의 파일 이름에서 `.java`를 뺀 이름을 카멜케이스로 나누고 **마지막 단어**를 그룹으로 씁니다.

| 규칙 | 예 |
|---|---|
| 소문자·숫자 뒤의 대문자에서 새 단어 | `AaaBbbController` → `Aaa` `Bbb` `Controller` |
| 대문자가 이어지면 처음 대문자 ~ 마지막에서 하나 앞 대문자까지가 한 단어 | `BeforeAAAController` → `Before` `AAA` `Controller`, `MyDAO` → `My` `DAO` |
| 숫자는 앞 단어에 붙음 | `Base64Encoder` → `Base64` `Encoder` |
| `COMPOUND_WORDS`의 말은 한 단어(기본 `LogIn`) | `UserLogIn` → `User` `LogIn` (마지막 단어 `LogIn`) |
| 영문자·숫자 이외(`_`, `-`, `$`)는 구분자 | `package-info` → `package` `info` |

### 2. ra(root ancestor) 그룹

`java-ancestors.csv`의 `root_ancestor_file_path`(최종 부모의 파일 경로)를 씁니다.
- 파일 경로가 없으면(`JDK`, `EXTERNAL`, `UNRESOLVED` 등) `root_ancestor`(완전한 이름)를 씁니다.
- `extends`가 없는 타입(`SELF`)은 자기 자신의 파일 경로가 됩니다.
- 타입을 읽지 못한 파일은 `(status)` 예: `(NO_TYPE)`, `(READ_ERROR)`.

### 3. rt(route) 그룹

`chain`(자신부터 최종 부모까지, ` > ` 구분)에서 **첫 요소(자기 자신)를 뺀 나머지**를, **최종 부모부터 아래로** ` < `로 이어 쓴 것이 route 패턴입니다(`최종 부모 < 그다음 부모 < 그다음 부모 …`).

```text
chain : aa.bb.MyController > dw.sd.AbstractPageController > sd.fw.AbstractController
route : sd.fw.AbstractController < dw.sd.AbstractPageController
```

- `extends`가 없는 타입(chain이 자기 자신뿐)은 chain 그대로(자기 자신의 완전한 이름).
- 타입을 읽지 못한 파일(chain이 빈 값)은 `(status)`.

## 실행

### 1. 소스 안의 설정값으로 실행 (인자 없음, 이클립스 기본)

`src/execute/Execute.java` 앞부분의 `EDIT HERE` 블록을 고친 다음 인자 없이 실행합니다.

```java
static final String TARGET_EXTENSION = "";            // 그룹화 대상 extension(하나). 비어 있으면 실행하지 않음(종료 코드 2)
static final String ANCESTOR_REPORT = "../java-ancestor-analyzer/reports"; // java-ancestors.csv, 결과 폴더, 또는 reports 폴더
static final String[] COMPOUND_WORDS = { "LogIn", };  // 한 단어로 보는 말
static final String OUT_DIR = "reports";
```

- `ANCESTOR_REPORT`에 reports 폴더를 주면 그 안의 `yyyyMMdd_HHmmss_…` 결과 폴더 중 가장 최신 것을 씁니다.

```powershell
.\run.cmd
```

### 2. 명령행 인자로 실행

인자를 하나라도 주면 `EDIT HERE`의 `TARGET_EXTENSION`, `ANCESTOR_REPORT`, `OUT_DIR`은 무시됩니다(`COMPOUND_WORDS`에는 `--compound-word`가 추가됨).

```powershell
.\run.cmd --extension mmmstorefront --compound-word LogOut
```

| 인자 | 설명 |
|---|---|
| `--extension <이름>` (또는 이름만) | 그룹화 대상 extension. 필수 |
| `--ancestor-report <csv\|폴더>` | 생략하면 `../java-ancestor-analyzer/reports` |
| `--compound-word <말>` | 여러 번 줄 수 있음 |
| `--out <폴더>` | 생략하면 `reports` |

### 종료 코드

| 코드 | 의미 |
|---|---|
| `0` | 정상 |
| `1` | 입력 CSV가 없음, 지정한 extension의 행이 없음, 또는 실행 오류 |
| `2` | 설정/인자 오류(extension 미지정 등) |

## 결과 파일

실행마다 `reports/yyyyMMdd_HHmmss_고유값/` 폴더에 만듭니다. CSV는 UTF-8(BOM), CRLF, 모든 값에 따옴표를 붙입니다.

| 파일 | 내용 |
|---|---|
| `name-groups.csv` | name 그룹별 파일 수 |
| `name-ra-groups.csv` | name → ra 그룹별 파일 수 |
| `name-ra-route-groups.csv` | name → ra → rt 그룹별 파일 수 |
| `name-ra-route-files.csv` | `name-ra-route-groups.csv`에 파일 행까지 넣은 전체 표 |
| `summary.csv` | 입력 CSV, extension, 입력 행 수, extension 행 수, 단계별 그룹 수 |

정렬 순서는 다음과 같습니다. 집계 행은 그 그룹의 하위 행 다음(마지막)에 옵니다.

| 단계 | 정렬 |
|---|---|
| name | `count_name` 내림차순, 같으면 이름순 |
| ra | `count_ra` 내림차순, 같으면 이름순 |
| rt | **상속 트리 순**(아래 참고) |

### rt(route) 정렬: 상속 트리 순

ra 그룹 안의 route를 최종 부모에서 내려가는 **상속 트리로 보고 깊이 우선**으로 나열합니다. 상속으로 이어진 route끼리 붙어서 나옵니다.

1. 최종 부모의 직계 자손
2. 최종 부모 < 그다음 부모의 직계 자손
3. 최종 부모 < 그다음 부모 < 그다음 부모의 직계 자손 …(그 가지를 끝까지 내려간 뒤)
4. 최종 부모의 다음 자식 가지

같은 부모 아래의 가지끼리는 **그 가지 아래 파일 수가 많은 순**, 같으면 타입 이름순입니다.

```text
sd.fw.AbstractController                                                     ← 최종 부모의 직계 자손
sd.fw.AbstractController < dw.sd.AbstractPageController                        ← AbstractPageController의 직계 자손
sd.fw.AbstractController < dw.sd.AbstractPageController < my.ListPageController  ← ListPageController의 직계 자손
sd.fw.AbstractController < zz.BaseController                                   ← 최종 부모의 다음 가지
```

- route에 중간 타입만 있고 그 타입을 직접 상속한 파일이 없으면 그 route 행은 없고, 바로 아래 가지가 이어서 나옵니다.

### `name-groups.csv`

```text
group,count
Controller,4
Adapter,1
```

### `name-ra-groups.csv`

```text
group_name,group_ra,count_name,count_ra,agg_flg_name,agg_flg_ra
Controller,C:/hybris/…/AbstractController.java,,3,0,1
Controller,C:/hybris/…/AuthenticationController.java,,1,0,1
Controller,,4,,1,0
Adapter,C:/hybris/…/DefaultServletAdapter.java,,1,0,1
Adapter,,1,,1,0
```

| 행 | `group_ra` | `count_name` | `count_ra` | `agg_flg_name` | `agg_flg_ra` |
|---|---|---|---|---|---|
| ra 집계(name 그룹 안에서) | ra | 빈 값 | 파일 수 | `0` | `1` |
| name 집계 | 빈 값 | 파일 수 | 빈 값 | `1` | `0` |

### `name-ra-route-groups.csv`

```text
group_name,group_ra,group_rt,count_name,count_ra,count_rt,agg_flg_name,agg_flg_ra,agg_flg_rt
Controller,C:/hybris/…/AbstractController.java,sd.sf.we.AbastractController,,,1,0,0,1
Controller,C:/hybris/…/AbstractController.java,sd.sf.we.AbastractController < ab.ac.av.AbstractPageController,,,2,0,0,1
Controller,C:/hybris/…/AbstractController.java,,,3,,0,1,0
Controller,C:/hybris/…/AuthenticationController.java,re.we.AuthenticationController,,,1,0,0,1
Controller,C:/hybris/…/AuthenticationController.java,,,1,,0,1,0
Controller,,,4,,,1,0,0
Adapter,C:/hybris/…/DefaultServletAdapter.java,sd.fd.DefaultServletAdapter,,,1,0,0,1
Adapter,C:/hybris/…/DefaultServletAdapter.java,,,1,,0,1,0
Adapter,,,1,,,1,0,0
```

| 행 | `group_ra` | `group_rt` | `count_name` | `count_ra` | `count_rt` | flag(name, ra, rt) |
|---|---|---|---|---|---|---|
| rt 집계 | ra | rt | 빈 값 | 빈 값 | 파일 수 | `0,0,1` |
| ra 집계 | ra | 빈 값 | 빈 값 | 파일 수 | 빈 값 | `0,1,0` |
| name 집계 | 빈 값 | 빈 값 | 파일 수 | 빈 값 | 빈 값 | `1,0,0` |

### `name-ra-route-files.csv` (전체 표)

`name-ra-route-groups.csv`의 맨 앞에 `file_name`, 맨 뒤에 `file_path`, `generated_source`, `original_extension` 열을 붙이고, 각 rt 집계 행 앞에 그 그룹의 **파일 행**(파일 경로순)을 넣은 표입니다. 분석 데이터 전체와 name·ra·rt 그룹 통계가 한 표에 모두 나옵니다.

```text
file_name,group_name,group_ra,group_rt,count_name,count_ra,count_rt,agg_flg_name,agg_flg_ra,agg_flg_rt,file_path,generated_source,original_extension
MyPage2Controller.java,Controller,C:/…/AbstractController.java,sd…AbastractController < ab…AbstractPageController,,,,0,0,0,C:/…/MyPage2Controller.java,FALSE,
MyPageController.java,Controller,C:/…/AbstractController.java,sd…AbastractController < ab…AbstractPageController,,,,0,0,0,C:/…/MyPageController.java,FALSE,
,Controller,C:/…/AbstractController.java,sd…AbastractController < ab…AbstractPageController,,,2,0,0,1,,,
…
,Controller,,,4,,,1,0,0,,,
```

- 파일 행: `file_name`(예: `MyPageController.java`), `count_*`는 모두 빈 값, `agg_flg_*`는 모두 `0`, `file_path`는 전체 경로.
- `generated_source`, `original_extension`: 파일 행에만 값이 있음. 빌드 때 다른 extension에서 복사된 파일(`web/addonsrc/<ext>/`, `web/commonwebsrc/<ext>/` 아래)이면 `TRUE`와 `<ext>`, 아니면 `FALSE`와 빈 값. `java-ancestors.csv`의 같은 이름 열을 옮기고, 그 열이 없는 예전 결과면 `relative_path`로 계산, 그것도 없으면 빈 값.
- 집계 행: `file_name`, `file_path`, `generated_source`, `original_extension`이 빈 값이고 나머지는 `name-ra-route-groups.csv`와 같음.
- 엑셀에서 `agg_flg_name`·`agg_flg_ra`·`agg_flg_rt`가 모두 `0`인 행으로 거르면 파일 목록, 하나가 `1`인 행으로 거르면 그 단계의 통계가 됩니다.

## 테스트

```powershell
.\test.cmd
```

카멜케이스(약어, `LogIn`), 파일 이름·ra·route 추출, 최신 결과 폴더 선택, 3단계 그룹 정렬, 각 CSV의 행 구성, extension 미지정/없음을 확인합니다.

## 소스 구조

```text
src/execute/Execute.java                                  실행 클래스: EDIT HERE 설정, 인자 처리, 콘솔 요약
src/com/sapcommerce/ancestorgroup/AncestorGroupAnalyzer.java  입력 찾기, 그룹화, CSV 출력
src/com/sapcommerce/ancestorgroup/CamelCase.java          카멜케이스 분리(복합어 지원)
src/com/sapcommerce/ancestorgroup/Csv.java                CSV 읽기/쓰기
test/com/sapcommerce/ancestorgroup/AncestorGroupAnalyzerTest.java  JUnit 없이 실행하는 테스트
```
