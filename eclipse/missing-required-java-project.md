# 이클립스: `missing required java project` 에러의 원인 위치 찾기

## 증상

- `xxxstorefront`를 이클립스에 임포트하면 `missing required java project: 'xxxfacades'` 에러가 발생한다.
- 그런데 패키지 뷰에서는 자바 소스 어디에도 에러 표시가 없다.

## 원인

자바 소스가 아니라 **프로젝트 설정(Build Path)에 난 에러**이다. `xxxstorefront`의 `.classpath`는 `xxxfacades` 프로젝트를 참조하는데, 워크스페이스에 그 프로젝트가 없거나 닫혀 있다는 뜻이다.

이클립스는 기본적으로 Build Path에 에러가 있으면 **컴파일을 아예 중단**한다. 그래서 `xxxfacades`를 쓰는 소스에 문제가 있어도 빨간 표시가 나오지 않는다.

## 소스의 어디가 문제인지 보는 방법

### 방법 1. 컴파일 중단 옵션 끄기 (전체를 볼 때)

1. `Window > Preferences > Java > Compiler > Building`을 연다.
2. **Abort build when build path errors occur**의 체크를 해제하고 적용한다.
3. `Project > Clean...`에서 `xxxstorefront`를 선택해 다시 빌드한다.
4. `Window > Show View > Problems`를 연다.

이제 `The import ... cannot be resolved` 같은 에러가 파일명, 줄 번호와 함께 나오고, 패키지 뷰에도 빨간 표시가 생긴다.

- 그대로라면 프로젝트 우클릭 `> Properties > Java Compiler > Building`에서 **Enable project specific settings**가 켜져 있는지 확인한다. 켜져 있으면 이쪽 설정이 우선하므로 여기서도 체크를 해제한다.
- Problems 뷰는 기본적으로 100건까지만 표시한다. 더 보려면 뷰 메뉴의 `Filters...`에서 제한을 늘린다.

### 방법 2. 텍스트 검색 (설정을 바꾸지 않고 볼 때)

`Ctrl+H > File Search`에서 `xxxfacades`의 패키지명(예: `com.xxx.facades`)을 `*.java, *.xml` 대상으로 검색하면 사용하는 곳을 찾을 수 있다. 실제 패키지명은 extension 이름과 다를 수 있다.

## 해결 방법

위에서 나오는 에러는 대부분 `xxxfacades`가 없어서 생긴 결과이므로, 소스를 고칠 필요는 없을 가능성이 크다.

| 상태 | 조치 |
| --- | --- |
| 프로젝트가 없음 | `File > Import > General > Existing Projects into Workspace`로 `xxxfacades`를 임포트한다 |
| 프로젝트가 닫혀 있음 | 프로젝트 우클릭 `> Open Project`를 선택한다 |

임포트한 뒤 `xxxfacades`에서도 `xxxcore` 등이 없다는 같은 에러가 날 수 있다. 이때는 의존하는 프로젝트도 차례로 임포트한다. 필요한 프로젝트는 `Properties > Java Build Path > Projects` 탭에서 `(missing)` 표시로 확인할 수 있다.

그 후 `Project > Clean...`을 해도 남는 에러가 실제로 소스에서 확인해야 할 문제이다. 확인이 끝나면 방법 1의 옵션은 원래대로 되돌려도 된다.
