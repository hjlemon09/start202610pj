# extension을 빌드하면 `.classpath`가 변하는가

- 확인일: 2026-12-23
- 대상: `extensioninfo.xml`에 `requires-extension`을 추가한 extension `xxx`

## 결론

**빌드하면 `.classpath` 파일은 변한다. `requires-extension`으로 추가한 extension의 항목이 `.classpath`에 추가된다.** (실제 빌드 결과로 확인)

`extensioninfo.xml`에 `asdf`를 `requires-extension`으로 추가하고 빌드한 뒤, `.classpath`에 추가되어 있던 항목은 다음과 같다.

```xml
<classpathentry exported="true" kind="src" path="/asdf" />
```

처음에는 "ant 빌드는 `.classpath`를 고치지 않는다"고 보았으나, 빌드 결과와 맞지 않으므로 이 설명은 채택하지 않는다.

### 아직 확인하지 않은 것

- 무엇이 `.classpath`를 바꾸는지(ant의 어느 타깃인지, 프로젝트가 따로 넣은 처리인지, 이클립스 플러그인인지)
- `requires-extension`을 삭제하고 빌드하면 `.classpath`의 항목도 삭제되는지
- 처음에 `.classpath`가 변하지 않는 것으로 보였던 이유

## 두 파일의 역할

| 파일 | 누가 쓰나 | 역할 |
| --- | --- | --- |
| `extensioninfo.xml` | ant 빌드, 서버 | 빌드 순서, 컴파일 classpath, 로드 순서 결정 |
| `.classpath` | 이클립스 | 이클립스 안의 컴파일, 자동완성, 에러 표시 |

두 파일의 내용이 어긋나면, ant 빌드는 성공하는데 이클립스에서만 에러가 나는 상태가 될 수 있다.

## 빌드 후 확인할 것

1. 빌드 전후의 `.classpath`를 비교한다(git으로 관리하고 있으면 `git diff`).
2. 추가한 extension의 항목이 있는지 본다. 형태는 다음과 같다.

   ```xml
   <classpathentry exported="true" kind="src" path="/추가한extension이름" />
   ```

3. 이클립스에서 프로젝트를 Refresh(F5)한다. 이클립스 밖에서 바뀐 파일은 Refresh 전까지 화면에 반영되지 않을 수 있다.

무엇이 바꾸는지 찾으려면 `platform`의 Ant XML과 extension의 `build.xml`, `buildcallbacks.xml`에서 `classpath`를 검색한다.

## 필요한 항목이 반영되지 않았을 때

### 방법 1. 직접 추가

이클립스에서 프로젝트 우클릭 `> Properties > Java Build Path > Projects` 탭 `> Add`로 의존 extension을 추가한다. 위 예시의 한 줄을 `.classpath`에 직접 넣어도 된다.

- `path`에는 폴더 경로가 아니라 `/` + 이클립스 프로젝트 이름을 적는다.
- 그 프로젝트도 워크스페이스에 임포트되어 열려 있어야 한다. 아니면 [`missing required java project` 에러](../../eclipse/missing-required-java-project.md)가 난다.
- 빌드하면 `.classpath`가 변하므로, 직접 추가한 항목이 다음 빌드 후에도 남아 있는지 확인한다.

SAP의 [Configurable Products 가이드][configurable]도 의존을 추가할 때 관련 `.classpath`를 `exported="true"`로 함께 고치라고 안내한다.

### 방법 2. `ant classpathgen`

`platform`이 아니라 해당 extension 폴더에서 실행하면 `.classpath`가 생성되었다는 [SAP Community 글][community]이 있다. 공식 문서로는 확인하지 못했으며, 버전에 따라 타깃이 없을 수도 있다. 기존 내용을 덮어쓸 수 있으므로 먼저 백업한다.

### 방법 3. SAP Commerce용 이클립스 플러그인

프로젝트 classpath를 extension 의존관계에 맞춰 동기화하는 기능이 있다.

[configurable]: https://help.sap.com/docs/SAP_COMMERCE/2a797fed80934746adc68fb1bbe23dd0/7ee358b29b1a46e285e5152268f527fc.html
[community]: https://community.sap.com/t5/crm-and-cx-q-a/how-to-re-regerate-eclipse-classpath-file/qaq-p/11978494
