# java-ancestor-group-analyzer

java-ancestor-analyzer의 결과(`java-ancestors.csv`)를 입력으로, **extension 하나** 안의 `.java` 파일을
1. 파일 이름의 **마지막 카멜케이스 단어**(`AaaBbbController` → `Controller`)로 그룹화하고,
2. **조상까지의 route 패턴**(chain에서 자기 자신을 뺀 것)으로 그룹화해서

그룹별 파일 수를 CSV로 출력합니다.

```text
extension-resource-analyzer ──▶ java-ancestor-analyzer ──(java-ancestors.csv)──▶ java-ancestor-group-analyzer
```

- Java 21 표준 라이브러리만 씁니다. 실행 클래스는 이 저장소의 규칙대로 `execute.Execute`입니다.

## 그룹화 방식

### 1. 이름 그룹(`name-groups.csv`)

`file_path`의 파일 이름에서 `.java`를 뺀 이름을 카멜케이스로 나누고 **마지막 단어**를 그룹으로 씁니다.

| 규칙 | 예 |
|---|---|
| 소문자·숫자 뒤의 대문자에서 새 단어 | `AaaBbbController` → `Aaa` `Bbb` `Controller` |
| 대문자가 이어지면 처음 대문자 ~ 마지막에서 하나 앞 대문자까지가 한 단어 | `BeforeAAAController` → `Before` `AAA` `Controller`, `MyDAO` → `My` `DAO` |
| 숫자는 앞 단어에 붙음 | `Base64Encoder` → `Base64` `Encoder` |
| `COMPOUND_WORDS`의 말은 한 단어(기본 `LogIn`) | `UserLogIn` → `User` `LogIn` (마지막 단어 `LogIn`) |
| 영문자·숫자 이외(`_`, `-`, `$`)는 구분자 | `package-info` → `package` `info` |

### 2. route 그룹(`route-groups.csv`)

`chain`(자신부터 최종 부모까지, ` > ` 구분)에서 **첫 요소(자기 자신)를 뺀 나머지**가 route 패턴입니다.

```text
chain : aa.bb.cc.MyListController > ab.ac.av.AbstractPageController > sd.sf.we.AbastractController
route :                             ab.ac.av.AbstractPageController > sd.sf.we.AbastractController
```

- `extends`가 없는 타입(chain이 자기 자신뿐)은 `(no parent)`.
- 타입을 읽지 못한 파일(chain이 빈 값)은 `(status)` 예: `(NO_TYPE)`, `(READ_ERROR)`.

### 3. 이름 그룹 × route(`name-route-groups.csv`)

이름 그룹마다 그 안을 다시 route 패턴으로 나누고, route 집계와 이름 그룹 집계를 한 표에 씁니다(3·5를 종합).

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
그룹은 `count` 내림차순(같으면 그룹 이름순), 그룹 안의 파일은 경로순입니다. 그룹마다 파일 행(`count` 빈 값, `agg_flag=0`) 다음에 집계 행(`file_path` 빈 값, `agg_flag=1`)이 옵니다.

### `name-groups.csv`, `route-groups.csv`

```text
file_path,group,count,agg_flag
C:/hybris/…/AbcAdapter.java,Adapter,,0
C:/hybris/…/AbbAdapter.java,Adapter,,0
,Adapter,2,1
```

### `name-route-groups.csv`

`name-groups.csv`와 `route-groups.csv`를 종합한 표입니다. 이름 그룹 안을 route 패턴으로 나누고, route 집계 행과 이름 그룹 집계 행을 함께 씁니다.

```text
file_path,name_group,route_group,name_count,route_count,name_agg_flag,route_agg_flag
C:/hybris/…/MyPageController.java,Controller,ab.ac.av.AbstractPageController > sd.sf.we.AbastractController,,,0,0
C:/hybris/…/MyPage2Controller.java,Controller,ab.ac.av.AbstractPageController > sd.sf.we.AbastractController,,,0,0
,Controller,ab.ac.av.AbstractPageController > sd.sf.we.AbastractController,,2,0,1
C:/hybris/…/MyController.java,Controller,sd.sf.we.AbastractController,,,0,0
,Controller,sd.sf.we.AbastractController,,1,0,1
,Controller,,3,,1,0
```

| 행 | `file_path` | `route_group` | `name_count` | `route_count` | `name_agg_flag` | `route_agg_flag` |
|---|---|---|---|---|---|---|
| 파일 | 경로 | route | 빈 값 | 빈 값 | `0` | `0` |
| route 집계(이름 그룹 안에서) | 빈 값 | route | 빈 값 | 파일 수 | `0` | `1` |
| 이름 그룹 집계 | 빈 값 | 빈 값 | 파일 수 | 빈 값 | `1` | `0` |

이름 그룹은 `name_count` 내림차순, 그 안의 route는 `route_count` 내림차순(같으면 이름순)입니다. 이름 그룹 집계 행은 그 그룹의 마지막에 옵니다.

### `summary.csv`

입력 CSV, extension, 입력 행 수, extension 행 수, 그룹 수.

## 테스트

```powershell
.\test.cmd
```

카멜케이스(약어, `LogIn`), 파일 이름·route 추출, 최신 결과 폴더 선택, 그룹 정렬, CSV 형식, extension 미지정/없음을 확인합니다.

## 소스 구조

```text
src/execute/Execute.java                                  실행 클래스: EDIT HERE 설정, 인자 처리, 콘솔 요약
src/com/sapcommerce/ancestorgroup/AncestorGroupAnalyzer.java  입력 찾기, 그룹화, CSV 출력
src/com/sapcommerce/ancestorgroup/CamelCase.java          카멜케이스 분리(복합어 지원)
src/com/sapcommerce/ancestorgroup/Csv.java                CSV 읽기/쓰기
test/com/sapcommerce/ancestorgroup/AncestorGroupAnalyzerTest.java  JUnit 없이 실행하는 테스트
```
