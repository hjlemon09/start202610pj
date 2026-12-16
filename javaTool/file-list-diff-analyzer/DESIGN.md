# 설계: 빌드 전후 리소스 목록 리포트 비교

> 이 설계대로 구현했습니다. 사용법과 결과 파일의 자세한 내용은 [README.md](README.md)를 봅니다.

SAP Commerce 폴더의 **모든 리소스 목록을 리포트(CSV)로 남기고**, 빌드 전 리포트와 빌드 후 리포트 **두 파일을 비교해서** 빌드가 무엇을 만들고, 바꾸고, 지웠는지 확인합니다.

도구는 두 개로 나눕니다.

| 단계 | 도구 | 하는 일 |
|---|---|---|
| 목록 리포트 만들기 | **file-list-analyzer** (기존 도구에 옵션 추가) | 폴더 하나를 훑어 파일·폴더 목록과 내용 해시를 CSV로 출력 |
| 리포트 비교 | **file-list-diff-analyzer** (새 도구) | 리포트 두 개를 읽어 생성·갱신·삭제를 판정하고 CSV로 출력 |

비교 도구는 **폴더를 다시 읽지 않고 리포트만 읽습니다.** 그래서 같은 폴더에서 그대로 빌드해도 되고(폴더를 복사할 필요 없음), 리포트를 남겨 두면 나중에 몇 번이든 다시 비교할 수 있습니다.

---

## 1. 사용 흐름

```text
C:\hybris\hybris ──(file-list-analyzer --hash --dirs)──▶ reports\A   (빌드 전 리포트)
        │
        └── ant clean all (같은 폴더에서 빌드)
        │
C:\hybris\hybris ──(file-list-analyzer --hash --dirs)──▶ reports\B   (빌드 후 리포트)

reports\A + reports\B ──(file-list-diff-analyzer)──▶ reports\C   (비교 결과)
```

```powershell
.\run.cmd --root C:\hybris\hybris --hash --dirs --exclude-dir log --exclude-dir temp
```

```powershell
.\run.cmd --before ..\file-list-analyzer\reports\20261216_100000_aaaa --after ..\file-list-analyzer\reports\20261216_103000_bbbb --name clean_all_result
```

여러 단계를 이어서 볼 때는 리포트를 단계마다 하나씩 만들고, 이웃한 리포트끼리 비교합니다.

| 리포트 | 시점 |
|---|---|
| R0 | 빌드 전 |
| R1 | `ant reinstall_addons` 후 |
| R2 | `ant clean all` 후 |
| R3 | `ant initialize` 후 |

R0→R1, R1→R2, R2→R3을 비교하면 단계별 변화가, R0→R3을 비교하면 전체 변화가 나옵니다.

---

## 2. file-list-analyzer 확장 (목록 리포트)

기존 동작과 기존 열은 그대로 둡니다. 옵션을 주지 않으면 지금과 같은 결과가 나옵니다.

### 2.1 추가하는 설정

| EDIT HERE | 인자 | 기본 | 내용 |
|---|---|---|---|
| `HASH` | `--hash` | `false` | 파일마다 SHA-256을 계산해 `sha256` 열에 기록 |
| `INCLUDE_DIRS` | `--dirs` | `false` | 폴더 목록을 `dirs.csv`로 출력(빈 폴더의 생성·삭제를 보기 위해) |
| `THREADS` | `--threads <n>` | `0` | 해시 계산 스레드 수. `0`이면 CPU 수 |

### 2.2 `files.csv` 열 추가

기존 열 **뒤에** 붙입니다. 기존 열을 읽는 쪽에 영향이 없도록 하기 위해서입니다.

| 열 | 내용 |
|---|---|
| (기존) `file_path`, `size`, `extension`, `file_name`, `relative_path`, `last_modified` | 그대로 |
| `last_modified_ms` (추가) | 수정 시각(epoch 밀리초). `last_modified`는 초 단위라서, 같은 폴더에서 빌드할 때 비교 정밀도를 위해 추가 |
| `sha256` (추가) | `--hash`일 때만 값이 있음. 읽지 못한 파일은 비어 있고 `errors.csv`에 기록 |

### 2.3 그 밖의 변경

| 항목 | 내용 |
|---|---|
| `dirs.csv` (새 파일, `--dirs`일 때) | `relative_path`, `last_modified` |
| 링크 | 지금은 폴더 링크만 따라가지 않음. 파일 링크도 목록에 넣지 않고 `errors.csv`에 `LINK`로 기록(build-diff-analyzer와 같은 규칙) |
| `summary.csv` 키 추가 | `hashed`(`true`/`false`), `include_dirs`, `dir_count`, `hash_error_count`, `format_version`(`2`) |
| `errors.csv` 열 추가 | 기존 `path`, `error` 뒤에 `kind`(`READ_ERROR` / `HASH_ERROR` / `LINK`), `relative_path` |

`relative_path`는 지금 Windows 구분자(`\`)로 출력됩니다. 비교 도구가 `/`로 바꿔서 맞추므로 출력 형식은 바꾸지 않습니다.

### 2.4 해시 계산

- 파일 목록을 다 만든 다음, 스레드 풀로 SHA-256을 계산합니다(build-diff-analyzer의 방식).
- 진행 상황을 10,000개마다 콘솔에 출력합니다.
- SAP Commerce 전체는 수십만 파일, 수 GB이므로 몇 분 걸릴 수 있습니다. `log`, `temp`, `data`(DB 파일) 같은 폴더를 `--exclude-dir`로 빼면 빨라집니다.

---

## 3. file-list-diff-analyzer (새 도구, 리포트 비교)

### 3.1 입력

| EDIT HERE | 인자 | 내용 |
|---|---|---|
| `BEFORE_REPORT` | `--before <path>` | 빌드 전 리포트. **리포트 폴더**(`reports/yyyyMMdd_...`) 또는 그 안의 `files.csv` 경로 |
| `AFTER_REPORT` | `--after <path>` | 빌드 후 리포트. 위와 같음 |
| `RESULT_NAME` | `--name <name>` | 본 결과 CSV 이름(`.csv` 생략). 기본 `report_diff_result` |
| `SCOPE` | `--scope <sub folder>` | 이 하위 폴더만 비교(예: `bin/custom`). `""`이면 전체 |
| `EXCLUDED_DIRS` | `--exclude-dir <name>` | 비교할 때 무시할 폴더 이름(리포트에 있어도 뺌) |
| `INCLUDE_UNCHANGED` | `--include-unchanged` | `UNCHANGED`도 본 결과에 출력 |
| `FIND_COPIES` | `--no-copies` | 생성된 파일과 해시가 같은 파일을 전 리포트에서 찾음(기본 켬) |
| `HYBRIS_ROOT` | `--hybris-root <folder>` | (선택) extension 이름을 `extensioninfo.xml`에서 읽을 때 쓸 실제 폴더 |
| `OUT_DIR` | `--out <dir>` | 결과 상위 폴더. 기본 `reports` |

리포트 폴더를 주면 그 안의 `files.csv`, `dirs.csv`(있으면), `summary.csv`, `errors.csv`를 읽습니다.

### 3.2 두 리포트가 비교할 수 있는지 먼저 확인

| 확인 | 결과가 맞지 않을 때 |
|---|---|
| 두 리포트에 `files.csv`가 있고, 필요한 열(`relative_path`, `size`)이 있음 | 오류, 종료 코드 `2` |
| `before`와 `after`가 같은 리포트 | 오류, 종료 코드 `2` |
| 두 리포트의 `root`가 같음 | 경고만. 다른 폴더끼리도 비교할 수 있음(예: base와 after1) |
| 두 리포트의 `excluded_dirs`가 같음 | 경고. 한쪽에서만 뺀 폴더는 통째로 생성·삭제처럼 보이므로, 그 차이를 `summary.csv`에 기록 |
| 두 리포트 모두 `hashed=true` | 아니면 경고하고 **판정 기준을 낮춤**(3.3) |
| 두 리포트 모두 `include_dirs=true` | 아니면 폴더 생성·삭제를 판정하지 않음(`summary.csv`에 기록) |
| 두 리포트 모두 `complete=true` | 아니면 경고, 결과는 내되 종료 코드 `1` |
| 리포트 시각 순서(`before`가 먼저 만들어졌는지) | 거꾸로면 경고만 |

### 3.3 판정

`relative_path`(`\`를 `/`로 바꾼 값)로 두 리포트의 행을 맞춥니다.

| change | 조건 |
|---|---|
| `CREATED` | after 리포트에만 있음 |
| `DELETED` | before 리포트에만 있음 |
| `MODIFIED` | 양쪽에 있고, 크기가 다르거나 SHA-256이 다름 |
| `UNCHANGED` | 양쪽에 있고, 크기와 SHA-256이 같음 |
| `UNKNOWN` | 한쪽의 해시가 비어 있어(읽지 못함) 판정할 수 없음 |

추가 열 `rewritten`: 두 리포트의 루트 폴더가 같고, `UNCHANGED`인데 수정 시각이 다르면 `true`(루트가 다르면 수정 시각은 의미가 없으므로 항상 `false`). 같은 폴더에서 빌드했을 때 **내용은 같은데 빌드가 다시 쓴 파일**을 알 수 있습니다(예: 다시 생성됐지만 결과가 같은 `gensrc`). `summary.csv`에도 그 수를 적습니다.

**해시가 없는 리포트일 때(판정 기준 `basis`):**

| basis | 언제 | `MODIFIED` 조건 |
|---|---|---|
| `sha256` | 두 리포트 모두 해시 있음 | 크기 또는 SHA-256이 다름 |
| `size-time` | 한쪽이라도 해시 없음 | 크기 또는 `last_modified_ms`(없으면 `last_modified`)가 다름 |

`basis`는 `summary.csv`와 콘솔에 나옵니다. 리포트의 `root`가 서로 다르면(따로 압축을 푼 폴더) 수정 시각은 의미가 없으므로, 해시가 없을 때는 크기만으로 판정하고 경고합니다.

폴더(`dirs.csv`)는 한쪽에만 있으면 `CREATED` / `DELETED`입니다.

### 3.4 extension 붙이기

build-diff-analyzer와 같은 규칙을 **리포트만으로** 적용합니다.

1. 두 리포트에서 이름이 `extensioninfo.xml`인 파일의 폴더를 모두 모읍니다(after 우선).
2. 파일마다 가장 가까운 상위의 extension 폴더를 찾습니다.
3. extension 이름은 기본으로 **폴더 이름**을 씁니다. 대부분 `<extension name="...">`과 같습니다.
4. `HYBRIS_ROOT`를 주면 그 폴더의 `extensioninfo.xml`을 실제로 읽어 이름을 정합니다. 폴더 이름과 다르면 그 값을 씁니다. 파일이 없으면(이미 지워진 extension) 폴더 이름을 씁니다.

`area`(extension 안의 첫 폴더: `gensrc`, `classes`, `web`, `resources` 등)도 build-diff-analyzer와 같습니다.

### 3.5 복사본의 원본 찾기

리포트에 해시가 있으면, `CREATED` 파일과 **SHA-256이 같은 before 파일**을 해시 맵으로 바로 찾습니다. build-diff-analyzer처럼 이름이 같은 파일로 후보를 좁힐 필요가 없고, 파일을 다시 읽지도 않습니다.

- 같은 해시를 가진 before 파일이 많을 수 있으므로(빈 파일, 같은 라이브러리 jar 등), 경로는 이름이 같은 것을 앞에 두고 최대 5개만 적습니다. 개수 열에는 전체 수를 적습니다.
- 크기가 0인 파일은 찾지 않습니다(모든 빈 파일이 같은 해시이므로).

### 3.6 출력

실행마다 `reports/yyyyMMdd_HHmmss_고유값/`에 만듭니다. CSV 형식은 저장소의 다른 도구와 같습니다(UTF-8 BOM, CRLF, 모든 값에 따옴표).

**`<RESULT_NAME>.csv` (본 결과)** — build-diff-analyzer와 열 구성을 맞춥니다.

| 열 | 내용 |
|---|---|
| `change` | 3.3의 판정 |
| `relative_path`, `parent_dir`, `file_name`, `file_extension` | 경로와 이름 |
| `extension`, `extension_relative_dir`, `path_in_extension`, `area` | 3.4 |
| `before_size`, `after_size`, `size_diff` | 크기와 그 차이 |
| `before_modified`, `after_modified`, `rewritten` | 수정 시각과 3.3의 `rewritten` |
| `before_sha256`, `after_sha256` | 리포트의 해시 |
| `same_content_in_before_count`, `same_content_in_before` | 3.5 |
| `before_path`, `after_path` | 리포트의 `file_path`(그 시점의 절대 경로) |
| `detail` | `UNKNOWN`의 이유 |

**그 밖의 파일**

| 파일 | 내용 |
|---|---|
| `extension-summary.csv` | (extension, `area`)별 변경 종류별 파일 수, `rewritten` 수, 크기 증감 |
| `directory-summary.csv` | 바뀐 폴더마다 폴더 자체의 생성·삭제와, 바로 아래 파일의 변경 종류별 수 |
| `problems.csv` | 두 리포트의 `errors.csv`를 합친 것(`side` 열로 구분)과, 비교하면서 생긴 문제(리포트의 행 형식 오류, 같은 경로가 두 번 나온 행 등) |
| `summary.csv` | 두 리포트의 경로와 `root`, 만들어진 시각, 3.2의 확인 결과와 경고, `basis`, 변경 종류별 수, `rewritten` 수, 복사본 수, 걸린 시간, `complete` |

### 3.7 종료 코드

| 코드 | 의미 |
|---|---|
| `0` | 정상(차이가 있어도 `0`) |
| `1` | 리포트 중 하나가 `complete=false`이거나, 비교 중 문제가 있음(`problems.csv`), 또는 실행 오류 |
| `2` | 설정/인자 오류(리포트가 없음, 형식이 다름, 같은 리포트 등) |

---

## 4. 소스 구조

### file-list-analyzer (변경)

```text
src/execute/Execute.java                     HASH, INCLUDE_DIRS, THREADS 설정과 인자 추가
src/com/tools/filelist/FileListAnalyzer.java 폴더 목록, 링크 처리, 해시 계산, 열·키 추가
test/com/tools/filelist/FileListAnalyzerTest.java  해시, dirs.csv, 링크, 옵션 없을 때 기존 형식 유지 확인 추가
```

### file-list-diff-analyzer (새로 만듦)

```text
src/execute/Execute.java                     EDIT HERE 설정, 인자 처리, 콘솔 요약
src/com/tools/filelistdiff/
├── ReportReader.java       리포트 폴더/파일 찾기, CSV 읽기(BOM, 따옴표, CRLF), summary.csv 읽기
├── ReportSnapshot.java     한 리포트의 파일·폴더 목록(relative_path 정규화)과 설정값
├── Compatibility.java      3.2의 확인과 basis 결정
├── FileListDiffAnalyzer.java  판정, extension 붙이기, 복사본 찾기, 집계
├── ReportWriter.java       결과 CSV 출력
└── Csv.java                CSV 쓰기
test/com/tools/filelistdiff/
└── FileListDiffAnalyzerTest.java  JUnit 없이 실행하는 테스트
build.cmd, run.cmd, test.cmd, .project, .classpath, README.md
```

다른 도구와 마찬가지로 Java 21 표준 라이브러리만 쓰고, 실행 클래스는 `execute.Execute`입니다. 판정 규칙, extension 찾기, 결과 CSV 형식은 build-diff-analyzer의 코드를 옮겨 와서 맞춥니다(다른 도구들처럼 각 도구가 혼자 빌드되도록 공유 라이브러리를 만들지 않고 복사).

---

## 5. 테스트 계획

**file-list-analyzer**

- 옵션이 없으면 `files.csv`의 기존 6열 값이 지금과 같음(추가 열만 늘어남)
- `--hash`: 알고 있는 내용의 SHA-256이 맞음, 읽지 못한 파일은 `HASH_ERROR`
- `--dirs`: 빈 폴더도 `dirs.csv`에 나옴, 제외 폴더는 나오지 않음

**file-list-diff-analyzer** (임시 폴더에 리포트 CSV를 직접 만들어 확인)

- 생성·삭제·크기가 다른 갱신·크기가 같고 해시가 다른 갱신·변경 없음
- `rewritten`: 해시가 같고 수정 시각이 다름
- 해시가 없는 리포트 → `basis=size-time`과 경고, `root`가 다르면 크기만으로 판정
- `excluded_dirs`가 다른 리포트 → 경고
- 폴더 생성·삭제(빈 폴더 포함), `dirs.csv`가 없으면 폴더 판정 생략
- `extensioninfo.xml`로 extension과 `area` 정하기, `HYBRIS_ROOT`로 이름 읽기
- 해시로 복사본 찾기, 빈 파일은 제외
- `\` 경로와 `/` 경로가 같은 행으로 맞춰짐
- 리포트 폴더 경로와 `files.csv` 경로 모두 입력으로 받음
- 따옴표 안의 쉼표·따옴표가 있는 경로 읽기
- 같은 리포트, 없는 리포트, 열이 없는 CSV → 종료 코드 `2`

---

## 6. 정해야 할 것

| 항목 | 제안 |
|---|---|
| 새 도구 이름 | `file-list-diff-analyzer` |
| `--hash`를 기본으로 켤지 | 끔. 기존 사용 방식과 속도를 바꾸지 않기 위해. 빌드 비교용으로 쓸 때는 `--hash --dirs`를 README의 예로 안내 |
| 빌드 명령(.bat) 실행까지 한 번에 할지 | 1차에서는 하지 않음. 리포트 만들기 → 빌드 → 리포트 만들기 → 비교를 사람이 차례로 실행. 필요하면 나중에 build-diff-analyzer의 `BuildStep`을 옮겨 와서 추가 |
