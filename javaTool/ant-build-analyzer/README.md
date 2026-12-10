# ant-build-analyzer

**Ant 빌드 xml**(`build.xml`, `resources/ant/*.xml`, `buildcallbacks.xml` 등)을 읽어서 Ant를 잘 몰라도 읽을 수 있는 형태로 바꿔 주는 범용 도구입니다.

- XML을 **들여쓰기한 의사 코드**로 바꿉니다(`IF … / ELSE`, `CALL MACRO …`, `FOR EACH …`). 각 줄에는 원본 줄 번호가 붙습니다.
- 키워드(예: `commonweb`)가 나온 곳마다 **어디서부터 호출되어 그곳에 도달하는지**(호출 경로)와 **어떤 조건에서 실행되는지**를 보여 줍니다.
- 시작 target(예: `all`)에서 무엇이 어떤 순서로 실행되는지 **호출 트리**를 그립니다.

모든 처리는 이 PC 안에서만 합니다. SAP Commerce 빌드 파일처럼 밖으로 내보낼 수 없는 파일도 그대로 분석하고, 결과만 보면 됩니다.

- Java 21 표준 라이브러리만 씁니다. 실행 클래스는 이 저장소의 규칙대로 `execute.Execute`입니다.
- 루트 요소가 `<project>`인 xml만 Ant 빌드 파일로 봅니다. Maven POM(`external-dependencies.xml` 등), Spring xml 등은 건너뜁니다.
- 폴더 심볼릭 링크·정션은 따라가지 않습니다.

## SAP Commerce에서 쓰는 예

`web/commonwebsrc`가 어떤 조건에서 만들어지는지 찾기:

```powershell
.\run.cmd C:\sap\hybris\bin\platform --keyword commonweb --start all
```

1. `trace.md`를 엽니다. `commonweb`이 나온 target·macrodef마다 호출 경로, 감싸는 `IF` 조건, 의사 코드가 나옵니다.
2. 조건이 프로퍼티(`IF isset(property=…)`)라면, 그 프로퍼티를 어디서 정하는지 `properties.csv`에서 찾습니다.
3. 의사 코드에 `TASK 이름   # java class …`가 나오면 그 부분은 Java로 구현된 Ant task입니다. XML만으로는 내부 동작을 알 수 없으므로 [jar-code-search](../jar-code-search) 등으로 그 클래스를 찾아봅니다.

extension의 `buildcallbacks.xml`까지 포함하려면 루트를 더 줍니다(`--root C:\sap\hybris\bin\platform --root C:\sap\hybris\bin\custom`). `hybris\bin` 전체를 줘도 되지만 xml 파일이 많아 시간이 더 걸립니다.

## 결과 파일

`OUT_DIR` 아래에 실행마다 `yyyyMMdd_HHmmss_고유값` 폴더를 만듭니다. CSV는 UTF-8(BOM), CRLF, 모든 값에 따옴표입니다.

| 파일 | 내용 |
|---|---|
| `trace.md` | **키워드를 줬을 때.** 키워드가 나온 정의마다 호출 경로(바깥 → 안쪽), 일치한 줄, 의사 코드(`>>`가 일치한 줄) |
| `calltree-<target>.txt` | **시작 target을 줬을 때.** 그 target에서 `depends`, `antcall`, macro 호출, `callback`, custom task를 따라간 트리. 호출마다 감싸는 조건(`when:`)을 붙임 |
| `outline/<파일 경로>.txt` | Ant 파일 하나 전체를 의사 코드로 바꾼 것 |
| `hits.csv` | 키워드 일치 한 건당 한 행: 파일, 줄, 요소, 일치한 곳(요소 이름/속성/본문), 감싸는 정의, 조건, 호출 경로 |
| `definitions.csv` | target, extension-point, macrodef, presetdef, scriptdef, taskdef/typedef: 위치, `depends`/`if`/`unless`, 파라미터, Java 클래스, 호출하는 곳 |
| `calls.csv` | 정의 사이의 호출 한 건당 한 행: 종류, 호출 대상, 찾았는지(`yes`/`no`/`dynamic`), 감싸는 조건 |
| `properties.csv` | 프로퍼티를 정하는 곳: `<property>`, `<condition property>`, `<available property>`, antcall `<param>`, `outputproperty` 등 |
| `files.csv` | 읽은 Ant 파일: project 이름, default target, import 목록, 정의 개수 |
| `problems.csv` | 읽지 못한 파일(`PARSE_ERROR`, `READ_ERROR`), 찾지 못한 시작 target(`START_TARGET_NOT_FOUND`) |
| `summary.csv` | 개수 요약 |

### 의사 코드 읽는 법

```text
    17 >> MACRO copy_commonweb(extname, dest="web/commonwebsrc")
    21      copy todir="${ext.@{extname}.path}/@{dest}"
    22 >>     fileset dir="${common.path}/commonweb/src"
```

| 표기 | 뜻 | 원래 XML |
|---|---|---|
| `TARGET a depends: b, c` | target. `b`, `c`가 먼저 실행됨 | `<target name="a" depends="b,c">` |
| `MACRO m(x, y="기본값")` | macrodef와 그 파라미터 | `<macrodef name="m"><attribute name="x"/>…` |
| `CALL MACRO m x="1"` | macro 호출. 본문이 그 자리에서 실행됨 | `<m x="1"/>` |
| `CALL TARGET t(p=v)` | `antcall`. target을 새로 실행 | `<antcall target="t"><param name="p" value="v"/>` |
| `CALL CALLBACK ext_before_build` | SAP Commerce의 buildcallbacks 호출 | `<callback extname="ext" target="before_build"/>` |
| `TASK t   # java class C` | Java로 만든 custom task | `<taskdef name="t" classname="C"/>`로 정의된 `<t/>` |
| `IF cond` / `ELSE IF` / `ELSE` | ant-contrib 조건문 | `<if><cond/><then>…</then><else>…</else></if>` |
| `SET p = true WHEN cond` | 조건이 참이면 프로퍼티 `p`를 정함 | `<condition property="p">` |
| `FOR EACH (for) list=…` | 반복 | `<for>`, `<foreach>`, `<foreachext>` |
| `isset(property=x)` | 프로퍼티 `x`가 정의되어 있음 | `<isset property="x"/>` |
| `${x}` / `@{x}` | 프로퍼티 값 / macro 파라미터 값 | |

### 호출 경로의 한계

- 이름이 `${…}`, `@{…}`로 실행 중에 정해지는 호출(`<antcall target="${t}"/>`)은 따라가지 못합니다. `calls.csv`에 `dynamic`으로 나옵니다.
- Java task 안에서 하는 일(파일 복사, 다른 target 실행 등)은 보이지 않습니다.
- 이름은 스캔한 모든 파일에서 전역으로 찾습니다(`<import>` 후와 같다고 봄). 같은 이름이 여러 파일에 있으면 같은 파일의 것을 먼저 쓰고, 없으면 모두 후보로 냅니다. 이름 뒤에 `[파일]`이 붙습니다.
- `<callback target="x"/>`는 이름이 `_x`로 끝나는 모든 target을 후보로 봅니다(SAP Commerce `buildcallbacks.xml` 규칙).

## 실행

### 1. 소스 안의 설정값으로 실행 (인자 없음, 이클립스 기본)

`src/execute/Execute.java` 앞부분의 `EDIT HERE` 블록을 고친 다음 인자 없이 실행합니다. 이클립스에서는 이 폴더를 프로젝트로 가져와(`.project`, `.classpath` 포함) `execute.Execute`를 Java Application으로 실행하면 됩니다. JRE System Library는 JavaSE-21이어야 합니다.

| 설정 | 내용 |
|---|---|
| `ROOTS` | 스캔할 폴더 또는 xml 파일(하위 폴더 포함). 비어 있으면 실행하지 않음(종료 코드 2) |
| `KEYWORDS` | 찾을 단어(대소문자 무시). 요소 이름, 속성 이름·값, 본문(script 등)에서 찾음 |
| `START_TARGETS` | 호출 트리를 그릴 시작 target |
| `EXCLUDED_DIRS` | 이 이름의 폴더(대소문자 무시)는 들어가지 않음. 기본 `.git`, `node_modules` |
| `MAX_CHAINS` | 정의 하나에 표시할 호출 경로 최대 개수(기본 20) |
| `MAX_DEPTH` | 호출 경로·호출 트리의 최대 깊이(기본 40) |
| `OUT_DIR` | 결과 상위 폴더(기본 `reports`) |

```powershell
.\run.cmd
```

### 2. 명령행 인자로 실행

인자를 하나라도 주면 `EDIT HERE` 설정은 **모두 무시**됩니다. 루트는 `--root` 없이 줘도 됩니다.

```powershell
.\run.cmd C:\sap\hybris\bin\platform --keyword commonweb --keyword addonsrc --start all --start build
```

| 인자 | 설명 |
|---|---|
| `--root <폴더 또는 파일>` (또는 그냥 경로) | 스캔할 곳. 여러 번 줄 수 있음. 필수 |
| `--keyword <단어>` | 찾을 단어. 여러 번 줄 수 있음 |
| `--start <target>` | 호출 트리를 그릴 target. 여러 번 줄 수 있음 |
| `--exclude-dir <이름>` | 들어가지 않을 폴더 이름. 여러 번 줄 수 있음(기본 `.git`, `node_modules`에 추가) |
| `--max-chains <n>`, `--max-depth <n>` | 생략하면 20, 40 |
| `--out <폴더>` | 생략하면 `reports` |

메모리 등 JVM 옵션은 `ANT_BUILD_ANALYZER_OPTS`로 넘깁니다. 예: `$env:ANT_BUILD_ANALYZER_OPTS='-Xmx2g'`

### 종료 코드

| 코드 | 의미 |
|---|---|
| `0` | 정상 |
| `1` | Ant 파일을 하나도 찾지 못했거나, 읽지 못한 파일 또는 찾지 못한 시작 target이 있음(`problems.csv`). 보고서는 그래도 만듦 |
| `2` | 설정·인자 오류 |

## 테스트

```powershell
.\test.cmd
```

임시 폴더에 작은 Ant 빌드(테스트용으로 지어낸 것)를 만들고 모든 보고서를 확인합니다.
