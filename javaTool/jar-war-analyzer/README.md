# jar-war-analyzer

지정한 루트 폴더 아래의 **모든 일반 파일을 재귀 탐색하여 `.jar`, `.war` 파일을 조사**합니다. 확장자는 대소문자를 구분하지 않습니다. Java 21 표준 라이브러리만 사용하며 실행 클래스는 `execute.Execute`입니다.

프로젝트 구조와 실행·리포트 출력 방식은 형제 프로젝트 `occ-response-analyzer`를 따릅니다. Eclipse 프로젝트 파일, `src`, `test`, `build.cmd`, `run.cmd`, `test.cmd`를 제공합니다.

## 실행

`src/execute/Execute.java`의 `EDIT HERE`를 수정하고 Eclipse에서 `execute.Execute`를 Java Application으로 실행합니다. JRE System Library는 JDK 21로 설정합니다.

```java
static final String ROOT = "C:/hybris";
static final String OUT_DIR = "reports";
```

인자 없이 실행하면 위 설정을 사용합니다.

```powershell
.\run.cmd
```

명령행 인자를 주면 `EDIT HERE` 설정을 모두 무시합니다. `--root`는 필수이고 `--out` 기본값은 `reports`입니다.

```powershell
.\run.cmd --root "C:/hybris" --out "C:/work/archive-reports"
```

상대 경로는 작업 디렉터리 기준입니다. Eclipse 기본 작업 디렉터리는 프로젝트 폴더입니다. 명령행에서는 이 프로젝트 폴더에서 실행하면 됩니다. `run.cmd`는 실행 전 빌드하고, `JAR_WAR_ANALYZER_OPTS`로 JVM 옵션을 받을 수 있습니다.

## 결과

실행마다 `reports/yyyyMMdd_HHmmss_고유값/`을 생성합니다. CSV는 기존 도구와 같이 **UTF-8 BOM, CRLF, 모든 필드 큰따옴표 감싸기**를 사용하며, 값 내부의 큰따옴표·쉼표·개행을 이스케이프합니다. 경로는 `/` 구분자를 사용하고 파일 목록은 절대 경로 순서로 정렬합니다.

| 파일 | 내용 |
|---|---|
| `archives.csv` | 검출한 JAR/WAR 한 파일당 한 행. 절대·상대 경로, 파일명, 종류, 크기(byte), 수정일(UTC), ZIP 항목 수, Manifest의 Implementation-Title/Version/Vendor, Main-Class, 읽기 상태 및 오류 |
| `issues.csv` | 경로별 탐색 실패, 건너뛴 링크·정션(`LINK`) 및 특수 파일(`OTHER`), 아카이브 읽기 실패와 오류 상세 |
| `summary.csv` | 루트, 시작·종료 시각(UTC), 탐색 완료 여부, 메타데이터 완료 여부, 방문 파일 수, 전체·종류별 개수와 크기, 읽기 오류 수, 문제 수 (`metric,value` 형식) |

Manifest나 해당 속성이 없으면 빈 값입니다. `entry_count`는 디렉터리 및 Manifest를 포함한 ZIP 항목 수이며, 클래스 개수가 아닙니다. 손상되거나 열 수 없는 아카이브도 목록에 남기며 `status=READ_ERROR`로 표시합니다.

`scan_complete=false`는 실제 탐색 실패 또는 특수 파일 생략으로 전체 범위를 확인하지 못했다는 의미입니다. 심볼릭 링크와 정션은 대상이 끊어져 있어도 `LINK`로 기록하고 생략하며, 이 생략은 `scan_complete`와 `archive_metadata_complete`를 false로 만들지 않습니다. `LINK`만 있는 실행은 종료 코드도 0입니다. 아카이브 자체 읽기 실패는 파일 검출에는 영향을 주지 않으므로 `archive_metadata_complete=false`로 구분합니다. 문제가 발생해도 가능한 범위를 계속 조사하고 리포트를 남깁니다. 종료 코드는 정상(링크 생략 포함) 0, 탐색·읽기·출력 문제 1, 잘못된 인자·루트 2입니다.

## 조사 범위와 한계

- 파일시스템에 존재하는 JAR/WAR 파일을 조사합니다. WAR/JAR 내부에 포함된 다른 JAR/WAR는 별도 파일 행으로 펼치지 않습니다.
- 숨김 폴더나 빌드 폴더를 이름으로 제외하지 않습니다. 심볼릭 링크는 순환과 루트 밖 탐색을 방지하기 위해 따라가지 않으며 문제 목록에 남깁니다.
- 아카이브를 추출하거나 코드를 실행하지 않습니다. ZIP 목록과 Manifest를 읽으며, 모든 엔트리의 내용·CRC·서명 검증은 수행하지 않습니다. `OK`는 무결성 인증을 의미하지 않습니다.
- 실행 중 파일이 변경되는 상황의 스냅샷은 보장하지 않습니다. 하드 링크는 발견된 경로마다 기록합니다.
- 목록은 메모리에 보관하며, 리포트 폴더는 탐색 완료 후 생성합니다. 출력 실패 시 부분 결과 경로를 오류 메시지에 남깁니다.

## 검증

```powershell
.\test.cmd
```

임시 폴더에서 재귀 탐색, 확장자 대소문자, 유사 확장자 제외, WAR 내부 JAR 범위, Manifest 유무, 손상 파일 유지, 크기·종류별 집계, 한글·쉼표·큰따옴표·개행 CSV 처리, 실행별 폴더, 빈 루트와 잘못된 루트를 검증합니다.


정상 대상·끊어진 대상·순환 경로의 링크도 검증합니다(Windows에서는 실제 정션 생성). 세 경로 모두 LINK로 생략되고 두 완료 상태가 true이며 명령행 종료 코드가 0인지 확인합니다. 실제 VISIT 오류는 계속 실패로 처리되는지도 검증합니다.
