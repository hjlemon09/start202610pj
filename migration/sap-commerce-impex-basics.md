# SAP Commerce ImpEx 기초 정리

- 작성일: 2026-12-15
- 범위: ImpEx 파일의 역할, impex 추가 시 필요한 작업(initialize 필요 여부), essentialdata와 projectdata의 차이
- 주의: 일반적인 SAP Commerce 동작을 정리한 것이다. 프로젝트의 impex 배치 위치, 파일 이름 규칙, update 옵션은 팀 규칙과 사용 중인 버전 문서로 확인할 것.

## 1. ImpEx 파일이란

ImpEx(Import/Export) 파일은 SAP Commerce의 **데이터를 넣고, 바꾸고, 지우고, 꺼내는 데 쓰는 텍스트 파일**이다. CSV와 비슷한 형식이고 확장자는 `.impex`이다.

> **items.xml이 "테이블(타입) 구조"를 정의한다면, impex는 그 구조에 "실제 데이터"를 채우는 파일이다.**

### 1.1 주요 용도

- **초기 데이터 넣기**: 언어, 통화, 국가, 사용자 그룹, 권한 같은 시스템에 꼭 필요한 데이터(essential data)
- **샘플·프로젝트 데이터 넣기**: 상품, 카테고리, 가격, 재고, CMS 페이지·컴포넌트, 스토어 설정 등(project data)
- **운영 중 데이터 수정**: 가격을 한꺼번에 바꾸거나 설정 값을 고치는 일
- **데이터 내보내기(export)**: DB의 데이터를 파일로 꺼내기

### 1.2 형식 예시

```
INSERT_UPDATE Product; code[unique=true]; name[lang=ja]; catalogVersion(catalog(id), version)
                     ; P001             ; サンプル商品    ; myProductCatalog:Staged
                     ; P002             ; テスト商品      ; myProductCatalog:Staged
```

- 첫 줄(헤더): **무엇을 할지**(`INSERT_UPDATE`), **어떤 타입인지**(`Product`), **어떤 속성에 넣을지**(`code`, `name` …)를 적는다.
- 그 아래 줄: 실제 데이터가 한 줄에 한 건씩 온다. 구분자는 `;`이다.
- `[unique=true]`: 이미 있는 데이터인지 판단하는 키이다.
- `catalogVersion(catalog(id), version)`: 다른 객체를 참조하는 방법이다. 위 예에서는 카탈로그 ID와 버전으로 카탈로그 버전을 찾는다.

### 1.3 주요 모드

| 모드 | 의미 |
|---|---|
| `INSERT` | 새로 추가한다. 이미 있으면 오류가 난다. |
| `UPDATE` | 이미 있는 데이터만 수정한다. |
| `INSERT_UPDATE` | 없으면 추가하고, 있으면 수정한다. 가장 많이 쓴다. |
| `REMOVE` | 삭제한다. |

이 밖에 `$변수` 매크로, 기본값 지정, BeanShell/Groovy 스크립트 같은 기능도 있다.

### 1.4 실행 방법

- **HAC → Console → ImpEx Import**에서 직접 실행한다.
- **initialize / update 때 자동 import**된다. extension의 essential·project data나 `@SystemSetup` 클래스에서 지정한 파일이 대상이다(3장 참고).
- **Hot Folder**, **CronJob**, Backoffice의 ImpEx 기능으로도 실행할 수 있다.

## 2. impex 파일을 추가하면 `ant initialize`가 필요한가

**필요 없다.** `initialize`는 DB의 데이터를 모두 지우고 처음부터 다시 만드는 작업이라, 데이터를 하나 넣으려고 쓰기에는 너무 위험하다. 보통은 아래 방법 중 하나로 충분하다.

### 2.1 상황별 방법

1. **그 impex를 지금 한 번만 넣고 싶을 때**
   - HAC의 **Console → ImpEx Import**에 붙여 넣거나 파일을 올려서 실행한다.
   - 빌드, 재시작, update가 모두 필요 없어서 가장 빠르다.
2. **자동으로 읽히는 위치나 이름 규칙에 맞춰 추가했을 때** (예: `essentialdata-*.impex`, `projectdata-*.impex`, 또는 `@SystemSetup` 클래스에서 import하는 경우)
   - 이런 파일은 initialize 때뿐 아니라 **update 때도 import된다**.
   - 그래서 **Update running system**이면 된다.
     - HAC: **Platform → Update**에서 essential data 생성과 해당 extension의 project data import에 체크
     - 또는 명령으로 실행: `ant updatesystem`
3. **다른 환경(다른 개발자, 테스트, 운영)에도 반영해야 할 때**
   - 2번처럼 essential/project data로 넣어 두고 배포 후 update를 돌리는 방식이 일반적이다.

### 2.2 주의할 점

- update는 실행할 때마다 essential data를 다시 import한다. 그래서 impex는 `INSERT_UPDATE`처럼 **여러 번 돌려도 결과가 같게** 작성하는 것이 좋다. `INSERT`만 쓰면 두 번째 실행에서 중복 오류가 날 수 있다.
- **items.xml(타입 정의)도 바꿨다면** impex만 추가한 경우와 다르다. 이때는 `ant all`로 빌드한 다음 update가 필요하다. 이 경우에도 initialize는 필요 없다.
- 운영 서버처럼 데이터가 쌓인 환경에서는 initialize를 하면 안 된다. initialize는 로컬 개발 환경을 완전히 새로 만들 때만 쓴다.

## 3. essentialdata와 projectdata의 차이

둘 다 initialize나 update 때 자동으로 import되는 impex이다. 차이는 **무엇을 넣는지**, 그리고 **언제 import되는지**이다.

### 3.1 비교

| | **essentialdata** | **projectdata** |
|---|---|---|
| 의미 | 시스템이 **동작하는 데 꼭 필요한** 데이터 | 프로젝트·업무용 데이터나 샘플 데이터 |
| 예시 | 언어, 통화, 국가, 단위, 기본 사용자 그룹·권한, 필수 설정 값 | 스토어, 사이트, 카탈로그, 상품, 가격, CMS 페이지·컴포넌트, 테스트용 사용자 |
| 없으면 | 시스템이 제대로 돌지 않는다 | 시스템은 돌지만 쓸 데이터가 없다 |
| initialize 때 | **항상** import된다 | 선택한 extension의 것만 import된다 |
| update 때 | "Create essential data"에 체크하면 import된다(보통 기본으로 체크됨) | extension별 체크박스에서 **선택한 것만** import된다 |
| 순서 | 먼저 (모든 extension의 essential data) | 그 다음 |

### 3.2 자동 import 대상이 되는 방법

1. **파일 이름 규칙**
   - extension의 `resources/impex/` 아래에 `essentialdata*.impex` 또는 `projectdata*.impex`라는 이름으로 두면 자동으로 import 대상이 된다.
   - 이 패턴은 properties로 바꿀 수도 있다. 정확한 키 이름은 사용 중인 버전 문서에서 확인할 것.
2. **`@SystemSetup` 클래스**

   ```java
   @SystemSetup(type = SystemSetup.Type.ESSENTIAL, process = SystemSetup.Process.ALL)
   public void createEssentialData(SystemSetupContext context) {
       importImpexFile(context, "/myext/import/essential/xxx.impex");
   }

   @SystemSetup(type = SystemSetup.Type.PROJECT, process = SystemSetup.Process.ALL)
   public void createProjectData(SystemSetupContext context) { ... }
   ```

   - `type`으로 essential인지 project인지를 정한다.
   - `process`로 언제 실행할지(INIT, UPDATE, ALL)를 정한다.
   - accelerator 기반 프로젝트에서 많이 쓰는 방식이다. 예를 들어 `*initialdata` extension이 여기에 해당한다.

### 3.3 실무에서 주의할 점

- **essentialdata는 update 때마다 다시 import된다.** 그래서 `INSERT_UPDATE`처럼 여러 번 돌려도 같은 결과가 나오게 작성해야 한다. 운영에서 사람이 바꾼 값을 essential data가 덮어쓰지 않는지도 확인해야 한다.
- **projectdata는 선택한 경우에만 import된다.** 그래서 로컬이나 테스트 환경에서는 샘플 데이터까지 넣고, 운영 환경에서는 필요한 것만 고르거나 아예 넣지 않는 식으로 나눠 쓰기도 한다.
- 어떤 데이터를 어느 쪽에 둘지의 기준
  - 이 데이터가 없으면 **어느 환경에서든 시스템이 안 돌면** essential에 둔다.
  - **환경이나 업무에 따라 달라지면** project에 둔다.

> **essentialdata = "항상 있어야 하는 기본 데이터", projectdata = "선택해서 넣는 업무·샘플 데이터"**
