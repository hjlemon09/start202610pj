# 간접 의존하는 extension의 자바 파일을 import할 수 있는가

- 작성일: 2026-12-23
- 대상: SAP Commerce 2211

## 결론

**`extensioninfo.xml`에 `requires-extension`으로 extension을 적으면, 그 extension뿐 아니라 그 extension이 의존하고 있는 모든 extension의 자바 파일도 `import`할 수 있게 된다.**

## 예

`xxxfacades`가 `xxxservices`에 의존하고, `xxxservices`가 `xxxcore`에 의존한다고 하자.

```text
xxxocc ──▶ xxxfacades ──▶ xxxservices ──▶ xxxcore
```

`xxxocc`의 `extensioninfo.xml`에는 `xxxfacades`만 적는다.

```xml
<requires-extension name="xxxfacades"/>
```

| extension | `xxxocc`에서 본 의존 | `xxxocc`에서 `import` |
| --- | --- | --- |
| `xxxfacades` | 직접 의존 | 할 수 있다 |
| `xxxservices` | 간접 의존 | 할 수 있다 |
| `xxxcore` | 간접 의존 | 할 수 있다 |

`requires-extension`을 추가한 뒤에는 `ant clean all`로 빌드해야 반영된다. 빌드 방법은 [하나의 extension만 빌드하는 방법](single-extension-build.md)을 참조한다.

## 주의점

- 중간의 extension이 의존을 제거하면 간접 의존도 끊긴다. 위의 예에서 `xxxfacades`가 `xxxservices`에 대한 의존을 제거하면, `xxxocc`에서 `xxxservices`와 `xxxcore`를 `import`한 코드는 컴파일되지 않는다(다른 경로로도 의존하고 있으면 제외).
- 그러므로 deprecated extension에 대한 의존을 제거할 때는, 그 extension을 거쳐 간접적으로 사용하던 클래스가 없는지도 확인한다.

## 아직 확인하지 않은 것

- 의존하는 extension의 web 모듈(`web/src`)에 있는 클래스도 `import`할 수 있는지. 위의 결론은 `src`의 클래스를 기준으로 보고, `web/src`는 따로 확인한다.
