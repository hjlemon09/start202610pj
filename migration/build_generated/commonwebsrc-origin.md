# `web/commonwebsrc`는 어디서 오는가

SAP Commerce(Accelerator) storefront의 `web/commonwebsrc/` 폴더에 있는 소스가 어디에서 왔는지, 그리고 그 도입 방식이 어디에 명시되어 있는지 정리한 문서입니다.

## 1. 결론

| 항목 | 내용 |
|---|---|
| 원본 소스 | `acceleratorstorefrontcommons` AddOn의 `commonweb/src` 폴더 |
| 원본 위치 | `/hybris/bin/modules/core-accelerator/acceleratorstorefrontcommons/commonweb/src` |
| 복사되는 위치 | `<storefront>/web/commonwebsrc/acceleratorstorefrontcommons/` (예: `yacceleratorstorefront/web/commonwebsrc/acceleratorstorefrontcommons`) |
| 복사 시점 | 빌드할 때 (`ant build` / `ant clean all`) |
| 복사 대상 | `acceleratorstorefrontcommons`에 의존하는 모든 확장 (web module이 있는 확장). 실제 확인 결과는 [4. 실제 확인 결과](#4-실제-확인-결과-2026-12-10) |
| 들어있는 내용 | 공통 웹 리소스: 추상 컨트롤러, 폼 데이터 객체(Form), 밸리데이터(Validator) 등 |

## 2. 도입 방식 (어디에 명시되어 있나)

SAP 공식 문서 **"acceleratorstorefrontcommons AddOn"** 페이지의 `commonweb Folder` 절과 `Installation` 절에 명시되어 있습니다.

### 2-1. commonweb 폴더 (공식 문서 요약)

- `acceleratorstorefrontcommons`를 "common Web extension"으로 만드는 것은 `commonweb` 폴더의 존재 자체입니다.
- `commonweb` 아래 `src` 폴더에 공통 웹 리소스(추상 컨트롤러, 폼 데이터 객체, 밸리데이터 등)가 들어 있습니다.
- 빌드할 때, `acceleratorstorefrontcommons` AddOn에 의존하는 모든 확장에 대해 이 Java 파일들이 storefront 확장의 `web/commonwebsrc/acceleratorstorefrontcommons`로 들어가 컴파일됩니다.

즉, **복사 경로를 직접 적는 별도 설정 파일은 없습니다.** "의존 관계 선언 + 원본 쪽 `commonweb` 폴더의 존재"만으로 플랫폼 빌드가 복사와 컴파일을 수행합니다.

### 2-2. 설정해야 하는 곳 (Installation 절)

일반 AddOn과 달리 **`ant addoninstall`이 필요 없습니다.** 다음 두 가지만 설정하면 됩니다.

1. `config/localextensions.xml`에 확장 등록

   ```xml
   <extension dir="${HYBRIS_BIN_DIR}/ext-accelerator/acceleratorstorefrontcommons"/>
   ```

2. storefront 확장의 `extensioninfo.xml`에 의존성 선언 ← **이것이 commonwebsrc 복사의 트리거**

   ```xml
   <requires-extension name="acceleratorstorefrontcommons" />
   ```

   이미 시스템을 초기화한 뒤에 추가했다면 `ant clean all`을 실행합니다.

추가로, `acceleratorstorefrontcommons`의 Spring 컨텍스트 파일 위치는 storefront 확장의 프로퍼티(`project.properties`)에 정의됩니다.

```properties
yacceleratorstorefront.additionalWebSpringConfigs.acceleratorstorefrontcommons=classpath:/acceleratorstorefrontcommons/web/spring/acceleratorstorefrontcommons-spring.xml
```

## 3. 실제 빌드 동작

- 플랫폼 ant 빌드(`hybris/bin/platform/resources/ant/` 아래 빌드 스크립트)가 의존 확장의 `commonweb/src`를 찾아 `web/commonwebsrc/<확장명>`으로 복사합니다. 빌드 로그에는 `copyCommonWebToExtension` 단계로 나타납니다.
- 정확한 매크로 위치는 설치본에서 확인할 수 있습니다.

  ```powershell
  Select-String -Path "hybris\bin\platform\resources\ant\*.xml" -Pattern "commonweb" -List
  ```

## 4. 실제 확인 결과 (2026-12-10)

우리 프로젝트의 설치본(개발 PC)에서 직접 조사한 결과입니다.

### 4-1. commonweb 폴더가 생성된 확장

모든 확장을 대상으로 조사한 결과, `web/commonwebsrc`가 생성된 확장은 **다음 두 개뿐**이었습니다.

| 확장 | 종류 |
|---|---|
| `customstorefront` | 우리 storefront 확장 |
| `yacceleratorstorefront` | SAP 기본 storefront 템플릿 확장 |

나머지 확장에는 생성되지 않았습니다. 두 확장의 공통점은 다음 두 가지입니다.

1. **web module이다**: `extensioninfo.xml`에 `<webmodule …/>`이 기술되어 있음
2. **`acceleratorstorefrontcommons`에 의존한다**: `extensioninfo.xml`에 `<requires-extension name="acceleratorstorefrontcommons"/>`가 기술되어 있음

따라서 `commonwebsrc` 생성 조건은 **"`<webmodule>`이 있는 확장" + "`acceleratorstorefrontcommons`를 `requires-extension`으로 선언"** 입니다. 이는 [2-1](#2-1-commonweb-폴더-공식-문서-요약)의 공식 문서 설명, 그리고 비공식 자료(clutcher.dev)의 "web module이 있는 모든 의존 확장" 설명과 일치합니다.

### 4-2. 빌드 xml에서 호출 경로를 추적한 결과

[ant-build-analyzer](../../javaTool/ant-build-analyzer)로 `bin/platform`, `bin/modules`, `bin/custom`의 Ant 빌드 xml을 분석하고, 다음 두 가지 검색을 함께 했습니다.

- [jar-decompiler](../../javaTool/jar-decompiler) 결과(jar를 풀고 `.class`를 `.java`로 복원한 폴더)의 `.java`, `.xml`
- `C:/hybris` 아래 모든 파일

그 결과는 다음과 같습니다.

- `yacceleratorstorefront_before_build` 매크로는 **정의부만** 찾았습니다.
- 이 매크로를 **실행(호출)하는 부분은** xml과 복원한 Java 어디에서도 **찾지 못했습니다.**

**해석(추정, 미확인)**
- `<확장명>_before_build`는 SAP 빌드 콜백 규칙에 따른 이름입니다. 각 확장의 `buildcallbacks.xml`에 정의합니다.
- 플랫폼 빌드는 이 매크로를 `<callback extname="…" target="before_build"/>`처럼 확장명과 단계 이름을 **실행 중에 조합해서** 호출하는 것으로 보입니다.
- 그래서 `yacceleratorstorefront_before_build`라는 완성된 이름으로 검색해도 호출하는 곳이 나오지 않는 것으로 판단됩니다.

### 4-3. 조사 결론

- `web/commonwebsrc` 생성 여부는 확장의 `extensioninfo.xml`만 보면 판단할 수 있습니다. `<webmodule>`과 `requires-extension acceleratorstorefrontcommons`가 둘 다 있는지 확인하면 됩니다.
- 빌드 스크립트 내부의 정확한 호출 지점(어느 코드가 복사를 실행하는지)은 끝까지 특정하지 않고 조사를 마쳤습니다.

## 5. 주의사항

- `commonwebsrc`는 **빌드 산출물(build generated)** 입니다. 여기서 직접 수정하면 다음 빌드에서 원본으로 덮어써집니다. git에서도 보통 ignore 대상입니다.
- 수정이 필요하면 원본(`acceleratorstorefrontcommons/commonweb/src`)을 바꾸지 말고, storefront나 커스텀 AddOn에서 상속·오버라이드합니다.
- web module이 있는 모든 의존 확장에 복사되므로, storefront가 아닌 확장이 `acceleratorstorefrontcommons`에 불필요하게 의존하면 빌드·기동 시간이 늘어납니다.
- 비슷하지만 다른 메커니즘: 일반 AddOn은 `acceleratoraddon/web/src`가 `web/addonsrc/<addon명>`으로 복사되며, `ant addoninstall`로 등록합니다.
- `acceleratorstorefrontcommons`는 **2205부터 deprecated** 입니다(Accelerator UI deprecation). Composable Storefront로 마이그레이션할 때 이 공통 웹 코드는 이관 대상이 아닙니다.

## 6. 근거 문서

### SAP 공식 문서

- **acceleratorstorefrontcommons AddOn** (Accelerators, Version 2211) — `commonweb Folder`, `Installation` 절
  https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/7e47d40a176d48ba914b50957d003804/8abe0978866910149e909bc3753ba6ef.html?locale=en-US&version=v2211
  (목차에서는 B2C Accelerator 아래에 있지만 B2B 등 여러 Accelerator가 함께 쓰는 공통 AddOn의 페이지이며, B2B 전용 페이지는 따로 없음)
- **Extensions and AddOns** (확장 목록: acceleratorstorefrontcommons의 설명과 deprecated 버전 2205)
  https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/8bc0c14886691014a0d4f274a720596f.html?version=v2211
- **Deprecation Status**
  https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/8bb15ed586691014a948d1553f4947cf.html?version=v2211

### 참고 (비공식)

- hybrismart — Learning by Examples: SAP Hybris OOTB Extensions and what is inside. Part 1. (commonweb 폴더는 빌드 시 처리된다는 설명)
  https://hybrismart.com/2018/05/12/learning-by-examples-sap-hybris-ootb-extensions-and-what-is-inside-part-1/
- Hybris start up optimizations (commonweb이 web module이 있는 모든 의존 확장에 복사된다는 설명과 그로 인한 빌드·기동 시간 영향)
  http://clutcher.dev/post/hybris/hybris_start_up_optimizations/
