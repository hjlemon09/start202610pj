# 하나의 extension만 빌드하는 방법

- 작성일: 2026-12-23
- 대상: SAP Commerce 2211(Windows)

## 결론

**platform 폴더가 아니라 빌드할 extension의 폴더에서 `ant` 명령을 실행한다.** 어느 명령을 쓸지는 `extensioninfo.xml`에 extension을 추가했는지로 정한다.

| 명령 | 컴파일 | `extensioninfo.xml`에 추가한 extension | 사용하는 경우 |
| --- | --- | --- | --- |
| `ant clean all` | 된다 | **반영된다** | `extensioninfo.xml`에 `requires-extension`을 추가했을 때 |
| `ant all` | 된다 | **반영되지 않는다** | 소스만 고쳤을 때 |

「반영된다」는 `extensioninfo.xml`의 `requires-extension`에 적은 extension의 클래스를 `import`해서 사용할 수 있게 된다는 뜻이다.

### `.classpath`의 재생성

위의 「반영」과는 별개이다. 빌드할 extension의 `buildcallbacks.xml`에 `.classpath`를 다시 만드는 매크로가 있으면, 그 extension만 `ant clean all`로 빌드해도 `.classpath`가 새로 생성된다. 매크로가 없으면 변하지 않는다. 자세한 내용은 [extension을 빌드하면 `.classpath`가 변하는가](classpath-update-on-build.md)를 참조한다.

## 순서

명령 프롬프트(cmd)에서 실행한다. `<HYBRIS_HOME>`은 `bin` 폴더가 있는 폴더이다.

1. platform 폴더에서 ant 환경을 설정한다. 창을 새로 열 때마다 한 번 필요하다.

   ```bat
   cd /d <HYBRIS_HOME>\bin\platform
   setantenv.bat
   ```

2. 같은 창에서 빌드할 extension의 폴더로 이동한다.

   ```bat
   cd /d <HYBRIS_HOME>\bin\custom\xxx
   ```

3. 빌드한다.

   ```bat
   ant clean all
   ```

   `extensioninfo.xml`을 바꾸지 않았으면 `ant all`로 충분하다.

## 주의점

- 빌드한 extension이 의존하는(`requires-extension`) extension도 함께 컴파일된다([SAP Community][qa]).
- 반대로, 빌드한 extension에 의존하는 쪽의 extension은 빌드 대상이 아니다. 다른 extension이 쓰는 클래스나 메서드를 바꿨으면 platform 폴더에서 전체를 빌드해서 컴파일 에러가 없는지 확인한다.

## 아직 확인하지 않은 것

- extension 폴더에서 `ant clean all`을 실행했을 때, `clean`이 의존하는 extension의 빌드 결과까지 지우는지

[qa]: https://answers.sap.com/questions/12761716/difference-between-ant-and-ant-all.html
