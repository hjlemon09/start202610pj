# extension을 빌드하면 `.classpath`가 변하는가

- 확인일: 2026-12-23
- 대상: `extensioninfo.xml`에 `requires-extension`을 추가한 extension `xxx`

## 결론

**다음 두 조건을 모두 만족하면 `.classpath`가 재작성되고, `requires-extension`으로 추가한 extension의 항목이 추가된다.** (실제 빌드 결과로 확인)

1. extension의 `buildcallbacks.xml`에 `.classpath`를 재작성하는 매크로가 있다.
2. `ant clean all`로 빌드한다.

| 재작성 매크로 | 빌드 명령 | `.classpath` |
| --- | --- | --- |
| 있음 | `ant clean all` | 재작성된다 |
| 있음 | `ant all` | 재작성되지 않는다 |
| 없음(`xxxocc`) | - | 변하지 않는다([아래](#빌드해도-classpath가-변하지-않는-extension) 참조) |

`extensioninfo.xml`에 `asdf`를 `requires-extension`으로 추가하고 빌드한 뒤, `.classpath`에 추가되어 있던 항목은 다음과 같다.

```xml
<classpathentry exported="true" kind="src" path="/asdf" />
```

처음에는 "ant 빌드는 `.classpath`를 고치지 않는다"고 보았으나, 위 조건에서는 재작성되므로 이 설명은 채택하지 않는다.

### 아직 확인하지 않은 것

- `xxxfacades`의 처리를 `xxxocc/buildcallbacks.xml`에 추가하면 `xxxocc`의 `.classpath`도 변하는지
- `requires-extension`을 삭제하고 빌드하면 `.classpath`의 항목도 삭제되는지
- `ant all`에서는 재작성되지 않는 이유(매크로가 호출되는 시점 등)

## 두 파일의 역할

| 파일 | 누가 쓰나 | 역할 |
| --- | --- | --- |
| `extensioninfo.xml` | ant 빌드, 서버 | 빌드 순서, 컴파일 classpath, 로드 순서 결정 |
| `.classpath` | 이클립스 | 이클립스 안의 컴파일, 자동완성, 에러 표시 |

두 파일의 내용이 어긋나면, ant 빌드는 성공하는데 이클립스에서만 에러가 나는 상태가 될 수 있다.

## 빌드 후 확인할 것

1. `ant clean all`로 빌드하고, 빌드 전후의 `.classpath`를 비교한다(git으로 관리하고 있으면 `git diff`).
2. 추가한 extension의 항목이 있는지 본다. 형태는 다음과 같다.

   ```xml
   <classpathentry exported="true" kind="src" path="/추가한extension이름" />
   ```

3. 이클립스에서 프로젝트를 Refresh(F5)한다. 이클립스 밖에서 바뀐 파일은 Refresh 전까지 화면에 반영되지 않을 수 있다.

## 빌드해도 `.classpath`가 변하지 않는 extension

### 확인한 것

| extension | `buildcallbacks.xml`의 `.classpath` 키워드 | 빌드 로그의 `Generating .classpath file for ...` | `.classpath` |
| --- | --- | --- | --- |
| `xxxfacades` | 있다 | 나온다 | - |
| `xxxocc` | 없다 | 나오지 않는다 | 파일은 있으나 빌드해도 변하지 않는다 |

`xxxocc`는 빌드 대상이고(빌드 로그로 확인), 추가한 extension의 항목이 `.classpath`에 이미 있었던 것도 아니다.

### 원인

`.classpath`를 생성하는 처리가 모든 extension에 공통으로 적용되는 것이 아니라 extension마다 `buildcallbacks.xml`에 들어 있고, `xxxocc`에는 그 처리가 없기 때문으로 판단한다. 처리를 추가해서 변하는 것까지 확인하면 확정된다.

### 조치

1. `xxxocc/.classpath`를 백업한다.
2. `xxxfacades/buildcallbacks.xml`에서 `.classpath`를 다루는 매크로를 찾아, 같은 처리를 `xxxocc/buildcallbacks.xml`에 추가한다. 옮길 때의 주의점은 [아래](#다른-extension의-처리를-옮길-때)를 본다.
3. `ant clean all`로 빌드해서 로그에 `Generating .classpath file for xxxocc`가 나오는지 확인한다.
4. `xxxocc/.classpath`에 추가한 extension의 항목이 있는지, 기존 항목이 사라지지 않았는지 백업과 비교한다.

## `buildcallbacks.xml`

개발자가 자기 extension의 빌드에 처리를 추가할 수 있도록 마련된 파일이다. `platform`의 빌드 파일을 고치지 않고 빌드 동작을 추가할 수 있다. 위치는 extension 폴더 바로 아래이다.

정해진 이름의 매크로를 적어 두면 빌드가 그 시점에 호출한다.

```xml
<project name="xxxocc_buildcallbacks">
    <macrodef name="xxxocc_after_build">
        <sequential>
            <echo message="xxxocc 빌드 후에 실행됨"/>
        </sequential>
    </macrodef>
</project>
```

이름은 `extension이름_시점` 형식이다. 자주 쓰는 시점은 다음과 같다.

| 매크로 이름 | 실행되는 때 |
| --- | --- |
| `xxxocc_before_build` | `xxxocc` 빌드 전 |
| `xxxocc_after_build` | `xxxocc` 빌드 후 |
| `xxxocc_before_clean` / `xxxocc_after_clean` | clean 전 / 후 |

`extgen`으로 만든 extension의 `buildcallbacks.xml`은 대부분 주석으로 된 설명과 예시뿐이다. 파일이 있어도 실제로는 아무 처리도 없을 수 있다.

### 다른 extension의 처리를 옮길 때

- 매크로 이름과 안에 적힌 extension 이름을 옮긴 곳의 이름으로 바꾼다. 매크로 이름이 다르면 호출되지 않는다.
- 같은 이름의 매크로가 이미 있으면 새로 만들지 않고 그 안에 내용을 추가한다.
- `.classpath`를 다시 생성하면 직접 추가한 항목이 사라질 수 있으므로, 처음 실행하기 전에 `.classpath`를 백업한다.
- 팀 전체와 서버의 빌드에도 적용되므로, 올리기 전에 팀에 공유한다.
- XML 문법이 틀리면 전체 빌드가 실패할 수 있다.

## 필요한 항목이 반영되지 않았을 때

### 방법 1. 직접 추가

이클립스에서 프로젝트 우클릭 `> Properties > Java Build Path > Projects` 탭 `> Add`로 의존 extension을 추가한다. 위 예시의 한 줄을 `.classpath`에 직접 넣어도 된다.

- `path`에는 폴더 경로가 아니라 `/` + 이클립스 프로젝트 이름을 적는다.
- 그 프로젝트도 워크스페이스에 임포트되어 열려 있어야 한다. 아니면 [`missing required java project` 에러](../../eclipse/missing-required-java-project.md)가 난다.
- 재작성 매크로가 있는 extension은 `ant clean all`을 하면 `.classpath`가 재작성되므로, 직접 추가한 항목이 그 후에도 남아 있는지 확인한다.

SAP의 [Configurable Products 가이드][configurable]도 의존을 추가할 때 관련 `.classpath`를 `exported="true"`로 함께 고치라고 안내한다.

### 방법 2. `ant classpathgen`

`platform`이 아니라 해당 extension 폴더에서 실행하면 `.classpath`가 생성되었다는 [SAP Community 글][community]이 있다. 공식 문서로는 확인하지 못했으며, 버전에 따라 타깃이 없을 수도 있다. 기존 내용을 덮어쓸 수 있으므로 먼저 백업한다.

### 방법 3. SAP Commerce용 이클립스 플러그인

프로젝트 classpath를 extension 의존관계에 맞춰 동기화하는 기능이 있다.

[configurable]: https://help.sap.com/docs/SAP_COMMERCE/2a797fed80934746adc68fb1bbe23dd0/7ee358b29b1a46e285e5152268f527fc.html
[community]: https://community.sap.com/t5/crm-and-cx-q-a/how-to-re-regerate-eclipse-classpath-file/qaq-p/11978494
