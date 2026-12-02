# jar-decompiler

분석대상 루트 경로 아래의 **모든 `*.jar`를 찾아**, output 루트 경로에 **같은 폴더 구조로 압축해제**하고, 나온 `.class` 파일을 **디컴파일해서 `.java`로** 만드는 도구입니다.

```text
분석대상 루트: C:/hybris          output 루트: C:/output
C:/hybris/bin/custom/aextension/a.jar
  -> C:/output/bin/custom/aextension/a/          (a.jar의 내용을 그대로 압축해제)
       com/example/Hello.class
       com/example/Hello.java                     (디컴파일 결과. .class 옆에 같은 이름으로)
       com/example/Hello$Inner.class              (안쪽 클래스는 Hello.java 안에 포함됨)
       META-INF/MANIFEST.MF ...
```

- 디컴파일러는 [CFR](https://www.benf.org/other/cfr/) 0.152(`lib/cfr-0.152.jar`, MIT 라이선스: `lib/CFR-LICENSE.txt`)를 씁니다. jar-code-search와 같은 jar입니다.
- 분석대상 폴더는 읽기만 합니다. 심볼릭 링크와 정션은 따라가지 않습니다.
- Java 21. 실행 클래스는 이 저장소의 규칙대로 `execute.Execute`입니다.

## 실행

### 1. 소스 안의 설정값으로 실행 (인자 없음, 이클립스 기본)

`src/execute/Execute.java` 앞부분의 `EDIT HERE` 블록을 고친 다음 인자 없이 실행합니다. 이클립스에서는 이 폴더를 프로젝트로 가져와(`.project`, `.classpath` 포함, `lib/cfr-0.152.jar`가 빌드 경로에 들어 있음) `execute.Execute`를 Java Application으로 실행하면 됩니다. JRE System Library는 JavaSE-21이어야 합니다.

```java
static final String SOURCE_ROOT = "C:/hybris";      // [필수] 분석대상 루트 경로
static final String OUTPUT_ROOT = null;             // [필수] output 루트 경로. null이면 SOURCE_ROOT와 같은 레벨에 "_jar"를 붙인 폴더
                                                    //   (예: C:/hybris -> C:/hybris_jar)
static final String[] TARGET_SUB_PATHS = {          // (선택) jar를 찾을 하위 폴더. 비워 두면 SOURCE_ROOT 전체
        // "bin/custom",
};
static final String[] EXCLUDED_DIRS = {};           // (선택) 들어가지 않을 폴더 이름(대소문자 무시)
static final boolean DECOMPILE = true;              // (선택) false: 압축해제만
static final String REPORT_DIR = "reports";         // (선택) 실행 결과 CSV의 상위 폴더
```

- 실행하면 사용한 설정과 jar마다 진행 상황(`[3/120] bin/custom/...`)이 출력됩니다.

```powershell
.\run.cmd
```

### 2. 명령행 인자로 실행

인자를 하나라도 주면 `EDIT HERE` 설정은 **모두 무시**됩니다.

```powershell
.\run.cmd C:\hybris C:\output --sub bin/custom
```

| 인자 | 설명 |
|---|---|
| `<SOURCE_ROOT>` (첫 번째 위치 인자, 필수) | 분석대상 루트 경로 |
| `[OUTPUT_ROOT]` (두 번째 위치 인자) | 생략하면 `<SOURCE_ROOT>_jar` |
| `--sub <상대 폴더>` | jar를 찾을 하위 폴더. 여러 번 줄 수 있음 |
| `--exclude-dir <이름>` | 들어가지 않을 폴더 이름. 여러 번 줄 수 있음 |
| `--no-decompile` | 압축해제만 함 |
| `--report <폴더>` | 결과 CSV 상위 폴더. 생략하면 `reports` |

메모리 등 JVM 옵션은 `JAR_DECOMPILER_OPTS`로 넘깁니다. 예: `$env:JAR_DECOMPILER_OPTS='-Xmx2g'`

### 종료 코드

| 코드 | 의미 |
|---|---|
| `0` | 모든 jar를 압축해제했고 실패가 없음(일부만 디컴파일된 클래스는 실패로 치지 않음) |
| `1` | 처리하지 못한 jar나 실패한 항목이 있음(`jars.csv`, `failures.csv` 참고), 또는 실행 오류 |
| `2` | 설정/인자 오류(예: `SOURCE_ROOT` 없음, `OUTPUT_ROOT`가 `SOURCE_ROOT` 안에 있음) |

## 처리 규칙

- **jar 찾기**: 파일 이름이 `.jar`로 끝나는(대소문자 무시) 일반 파일입니다. 경로 이름순으로 처리합니다.
- **output 폴더**: `OUTPUT_ROOT` + (jar의 `SOURCE_ROOT` 기준 상대 폴더) + (jar 이름에서 `.jar`를 뺀 이름). jar 이외의 파일은 복사하지 않습니다.
- **압축해제**: jar 안의 모든 항목을 그대로 풉니다. 이미 있는 파일은 덮어씁니다(지우지는 않음). jar 밖으로 나가는 경로(`../`, 절대 경로)를 가진 항목은 풀지 않고 `failures.csv`에 `UNSAFE_ENTRY`로 남깁니다.
- **jar 안의 jar**(`lib/x.jar` 등)는 파일로만 풀고, 다시 풀거나 디컴파일하지 않습니다. 개수는 `jars.csv`의 `nested_jars`에 나옵니다.
- **디컴파일**: 풀린 `.class`마다 같은 폴더에 같은 이름의 `.java`를 만듭니다(UTF-8).
  - 안쪽/익명 클래스(`Hello$Inner.class`, `Hello$1.class`)는 바깥 클래스(`Hello.class`)가 같은 폴더에 있으면 바깥 클래스의 `.java` 안에 포함되므로 따로 만들지 않습니다(`inner_classes_merged`). 바깥 클래스가 없으면 그 자체로 디컴파일합니다.
  - CFR이 일부 메서드를 복원하지 못하면 `.java`는 만들되 `PARTIAL_DECOMPILATION`으로 기록합니다. 해당 부분은 `.java` 안에 주석과 바이트코드로 남습니다.
  - 디컴파일 결과는 원래 소스와 같지 않습니다(변수 이름, 주석, 줄 번호 등).
- **안전장치**: `OUTPUT_ROOT`가 `SOURCE_ROOT`와 같거나 그 안에 있으면, 또는 `SOURCE_ROOT`가 `OUTPUT_ROOT` 안에 있으면 실행하지 않습니다(분석대상 폴더에 쓰지 않기 위해).
- Windows는 대소문자를 구분하지 않으므로, 같은 폴더의 jar 두 개가 같은 output 폴더를 쓰게 되면 두 번째 jar는 `OUTPUT_CONFLICT`로 건너뜁니다. jar 옆에 jar와 같은 이름의 폴더(`a.jar`와 `a/`)가 있으면 그 폴더 안의 jar 결과와 output 폴더가 겹치므로 `detail`에 적습니다.

## 시간

CFR은 이 PC에서 1초에 클래스 약 150개를 처리했습니다(`cfr-0.152.jar` 1,302개 클래스: 9초). SAP Commerce 전체(`C:/hybris`)에는 플랫폼과 서드파티 라이브러리 jar가 많아 몇 시간 걸릴 수 있습니다. 먼저 `TARGET_SUB_PATHS = {"bin/custom"}`처럼 범위를 좁히거나, `DECOMPILE = false`로 압축해제만 해서 jar 수와 클래스 수를 확인하는 것을 권장합니다.

## 결과 파일

output 폴더(압축해제 결과와 `.java`)와 별도로, 실행마다 `reports/yyyyMMdd_HHmmss_고유값/` 폴더에 CSV를 만듭니다. CSV는 UTF-8(BOM), CRLF, 모든 값에 따옴표를 붙입니다.

| 파일 | 내용 |
|---|---|
| `jars.csv` | jar마다 `status`(`DONE`, `BROKEN_JAR`, `OUTPUT_CONFLICT`, `ERROR`), output 폴더, 항목 수, 풀린 파일 수와 바이트 수, `nested_jars`, `class_files`, `decompiled_java_files`, `inner_classes_merged`, `partial_decompilations`, `decompile_failures` |
| `failures.csv` | 실패한 항목(`UNSAFE_ENTRY`, `EXTRACT_ERROR`, `DECOMPILE_ERROR`, `NO_DECOMPILED_OUTPUT`, `PARTIAL_DECOMPILATION`, `SEARCH_ERROR`) |
| `summary.csv` | 사용한 설정, jar 수, 파일/클래스/`.java` 수 합계, `complete`, 걸린 시간, 경고 |

## 테스트

```powershell
.\test.cmd
```

임시 폴더에 `javac`로 컴파일한 클래스(안쪽 클래스 포함)로 jar를 만들어 확인합니다.
- 기본 output 루트(`<source>_jar`)와 폴더 구조 미러링
- jar 찾기(제외 폴더, 대문자 `.JAR`), 하위 폴더 지정
- 압축해제, jar 안의 jar 개수
- CFR 디컴파일과 안쪽 클래스 포함
- `../` 항목 차단, 깨진 jar
- 압축해제만 하는 모드
- `OUTPUT_ROOT`가 `SOURCE_ROOT` 안에 있으면 거부
- CSV

## 소스 구조

```text
src/execute/
└── Execute.java                 실행 클래스: EDIT HERE 설정, 인자 처리, 콘솔 요약
src/com/javatool/jardecompile/
├── JarDecompiler.java           jar 찾기, 압축해제, CFR 디컴파일
├── ReportWriter.java            결과 CSV 출력
└── Csv.java                     CSV 쓰기 (extension-resource-analyzer와 같은 코드)
test/com/javatool/jardecompile/
└── JarDecompilerTest.java       JUnit 없이 실행하는 테스트
lib/
├── cfr-0.152.jar                디컴파일러
└── CFR-LICENSE.txt
```
