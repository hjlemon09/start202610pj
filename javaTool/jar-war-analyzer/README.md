# jar-war-analyzer

지정한 루트 폴더 아래의 **모든 일반 파일을 재귀 탐색하여 `.jar`, `.war` 파일을 조사**합니다. 확장자는 대소문자를 구분하지 않습니다. Java 21 표준 라이브러리만 사용하며 실행 클래스는 `execute.Execute`입니다.

프로젝트 구조와 실행·리포트 출력 방식은 형제 프로젝트 `occ-response-analyzer`를 따릅니다. Eclipse 프로젝트 파일, `src`, `test`, `build.cmd`, `run.cmd`, `test.cmd`를 제공합니다.

## 실행

`src/execute/Execute.java`의 `EDIT HERE`를 수정하고 Eclipse에서 `execute.Execute`를 Java Application으로 실행합니다. JRE System Library는 JDK 21로 설정합니다.

```java
static final String ROOT = "C:/hybris";
static final String OUT_DIR = "reports";
static final boolean NESTED_SCAN = true;   // jar/war 안의 jar/war를 재귀 조사하여 트리 작성. false면 조사 안 함
```

인자 없이 실행하면 위 설정을 사용합니다.

```powershell
.\run.cmd
```

명령행 인자를 주면 `EDIT HERE` 설정을 모두 무시합니다. `--root`는 필수이고 `--out` 기본값은 `reports`입니다. 내부 jar/war 조사는 기본으로 하며, `--no-nested`를 주면 하지 않습니다.

```powershell
.\run.cmd --root "C:/hybris" --out "C:/work/archive-reports"
```

상대 경로는 작업 디렉터리 기준입니다. Eclipse 기본 작업 디렉터리는 프로젝트 폴더입니다. 명령행에서는 이 프로젝트 폴더에서 실행하면 됩니다. `run.cmd`는 실행 전 빌드하고, `JAR_WAR_ANALYZER_OPTS`로 JVM 옵션을 받을 수 있습니다.

## 결과

실행마다 `reports/yyyyMMdd_HHmmss_고유값/`을 생성합니다. CSV는 기존 도구와 같이 **UTF-8 BOM, CRLF, 모든 필드 큰따옴표 감싸기**를 사용하며, 값 내부의 큰따옴표·쉼표·개행을 이스케이프합니다. 경로는 `/` 구분자를 사용하고 파일 목록은 절대 경로 순서로 정렬합니다.

| 파일 | 내용 |
|---|---|
| `archives.csv` | **jar/war 한 개당 한 행.** 파일시스템에서 검출한 JAR/WAR는 `depth`=`0`, 그 안에 있는 jar/war는 `depth`=`1` 이상(내부 조사를 할 때만)이고, 바깥 파일 바로 뒤에 트리 순서로 나옵니다. 아래 표 참고 |
| `nested-archive-tree.txt` | jar/war를 하나 이상 품은 파일마다 그 파일의 절대 경로와 내부 jar/war의 재귀 트리(내부 조사를 할 때만). 아래 예 참고 |
| `issues.csv` | 경로별 탐색 실패, 건너뛴 링크·정션(`LINK`) 및 특수 파일(`OTHER`), 아카이브 읽기 실패, 내부 jar/war 읽기 실패(`READ_NESTED_ARCHIVE`), 깊이 제한(`NESTED_DEPTH_LIMIT`)과 오류 상세 |
| `summary.csv` | 루트, 시작·종료 시각(UTC), 탐색 완료 여부, 메타데이터 완료 여부, 방문 파일 수, 전체·종류별 개수와 크기, 읽기 오류 수, 내부 조사 여부(`nested_scan`), 내부 jar/war를 품은 파일 수(`archives_with_nested`), 내부 jar/war 총수(`nested_archives_total`), 최대 깊이(`nested_max_depth`), 깊이 제한(`nested_depth_limit`), 내부 읽기 오류 수(`nested_read_errors`), 문제 수 (`metric,value` 형식) |

### 내부 jar/war 트리

`nested-archive-tree.txt` 예:

```text
C:/hybris/bin/custom/shop/web/shop.war  (WAR)
├── WEB-INF/lib/mid.jar  (JAR)
│   ├── lib/leaf.jar  (JAR)
│   └── lib/broken.jar  (JAR)  [READ_ERROR: java.util.zip.ZipException: ...]
└── WEB-INF/lib/plain.jar  (JAR)
```

- 첫 줄은 파일시스템에 있는 jar/war의 절대 경로이고, 그 아래는 jar/war 안의 항목 이름(경로)입니다. 내부 jar/war를 하나도 품지 않은 파일은 나오지 않습니다.
- 이름이 `.jar`/`.war`로 끝나는(대소문자 무시) 파일 항목을 내부 jar/war로 봅니다.

`archives.csv` 열:

| 열 | `depth` = `0`(파일시스템의 jar/war) | `depth` ≥ `1`(jar/war 안의 jar/war) |
|---|---|---|
| `root_archive_path`, `root_relative_path` | 그 파일의 절대 경로와 루트 기준 상대 경로 | 바깥(파일시스템) jar/war의 절대·상대 경로 |
| `depth` | `0` | 바깥 jar/war 바로 안이 `1`, 그 안이 `2` … |
| `archive_path` | 그 파일의 절대 경로 | 바깥 파일부터 이 항목까지의 전체 경로. 단계마다 `!/`로 이음(예: `C:/x/shop.war!/WEB-INF/lib/mid.jar!/lib/leaf.jar`) |
| `parent_archive_path` | 빈 값 | 바로 위(부모) jar/war의 `archive_path`. 깊이 1이면 바깥 파일의 절대 경로 |
| `entry_name` | 빈 값 | 부모 안에서의 항목 이름 |
| `file_name` | 파일명 | `entry_name`의 마지막 부분 |
| `type` | `JAR` / `WAR` | `JAR` / `WAR` |
| `size_bytes` | 파일 크기(byte) | 압축을 푼 크기(byte). 읽지 못하면 빈 값 |
| `last_modified_utc`, `entry_count` | 수정일(UTC), ZIP 항목 수 | 빈 값 |
| `implementation_title`, `implementation_version`, `implementation_vendor`, `main_class` | Manifest의 값 | 빈 값(읽지 않음) |
| `nested_archives_direct`, `nested_archives_total` | 바로 안 / 모든 깊이의 jar/war 수. 내부 조사를 하지 않으면 빈 값 | 이 항목 바로 안 / 모든 깊이의 jar/war 수 |
| `status`, `error` | `OK` / `READ_ERROR`(파일을 읽지 못함) | `OK`, `READ_ERROR`(내부 jar/war를 읽지 못함. 그 아래는 조사 못 함), `DEPTH_LIMIT`(깊이 제한을 넘어 열지 않음) |

- 행 순서: 파일시스템의 jar/war(절대 경로 순)마다 그 행(`depth` 0) 바로 뒤에 그 안의 jar/war를 트리 순서(부모 다음에 자식, 항목 순서)로 씁니다.
- 파일시스템의 jar/war만 보려면 `depth`가 `0`인 행만 거르면 됩니다.

- 디스크에 압축을 풀지 않습니다. 바깥 파일의 항목 목록을 읽고, 내부 jar/war는 부모 안에서 스트림으로 읽어 다시 그 안을 조사합니다. 그래서 내부 jar/war의 크기만큼 압축 해제 시간이 걸립니다.
- 깊이는 `10`까지 엽니다(`NestedArchiveScanner.MAX_DEPTH`). 그보다 깊은 jar/war는 행으로는 남기되 `DEPTH_LIMIT`으로 표시하고 열지 않습니다.
- 내부 jar/war 읽기 실패나 깊이 제한이 있으면 종료 코드는 1입니다. `scan_complete`(파일시스템 탐색)에는 영향을 주지 않습니다.

Manifest나 해당 속성이 없으면 빈 값입니다. `entry_count`는 디렉터리 및 Manifest를 포함한 ZIP 항목 수이며, 클래스 개수가 아닙니다. 손상되거나 열 수 없는 아카이브도 목록에 남기며 `status=READ_ERROR`로 표시합니다.

`scan_complete=false`는 실제 탐색 실패 또는 특수 파일 생략으로 전체 범위를 확인하지 못했다는 의미입니다. 심볼릭 링크와 정션은 대상이 끊어져 있어도 `LINK`로 기록하고 생략하며, 이 생략은 `scan_complete`와 `archive_metadata_complete`를 false로 만들지 않습니다. `LINK`만 있는 실행은 종료 코드도 0입니다. 아카이브 자체 읽기 실패는 파일 검출에는 영향을 주지 않으므로 `archive_metadata_complete=false`로 구분합니다. 문제가 발생해도 가능한 범위를 계속 조사하고 리포트를 남깁니다. 종료 코드는 정상(링크 생략 포함) 0, 탐색·읽기·출력 문제 1, 잘못된 인자·루트 2입니다.

## 조사 범위와 한계

- WAR/JAR 내부에 포함된 다른 JAR/WAR는 `archives.csv`의 `depth` 1 이상 행과 `nested-archive-tree.txt`에 나옵니다(Manifest 정보, 수정일, 항목 수는 읽지 않음).
- 숨김 폴더나 빌드 폴더를 이름으로 제외하지 않습니다. 심볼릭 링크는 순환과 루트 밖 탐색을 방지하기 위해 따라가지 않으며 문제 목록에 남깁니다.
- 아카이브를 추출하거나 코드를 실행하지 않습니다. ZIP 목록과 Manifest를 읽으며, 모든 엔트리의 내용·CRC·서명 검증은 수행하지 않습니다. `OK`는 무결성 인증을 의미하지 않습니다.
- 실행 중 파일이 변경되는 상황의 스냅샷은 보장하지 않습니다. 하드 링크는 발견된 경로마다 기록합니다.
- 목록은 메모리에 보관하며, 리포트 폴더는 탐색 완료 후 생성합니다. 출력 실패 시 부분 결과 경로를 오류 메시지에 남깁니다.

## 검증

```powershell
.\test.cmd
```

임시 폴더에서 재귀 탐색, 확장자 대소문자, 유사 확장자 제외, WAR 내부 JAR 범위, Manifest 유무, 손상 파일 유지, 크기·종류별 집계, 한글·쉼표·큰따옴표·개행 CSV 처리, 실행별 폴더, 빈 루트와 잘못된 루트를 검증합니다.

내부 jar/war 조사는 WAR 안의 JAR 안의 JAR(재귀 트리, 항목 순서, 크기, `!/` 경로), 깨진 내부 jar(`READ_ERROR`), 12단 중첩의 깊이 제한(`DEPTH_LIMIT`), 압축하지 않고 저장된(STORED, Spring Boot 형식) 내부 jar, 트리 텍스트와 CSV 출력, `--no-nested`에 해당하는 미출력을 검증합니다.


정상 대상·끊어진 대상·순환 경로의 링크도 검증합니다(Windows에서는 실제 정션 생성). 세 경로 모두 LINK로 생략되고 두 완료 상태가 true이며 명령행 종료 코드가 0인지 확인합니다. 실제 VISIT 오류는 계속 실패로 처리되는지도 검증합니다.
