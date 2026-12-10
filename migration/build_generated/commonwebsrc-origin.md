# `web/commonwebsrc`는 어디서 오는가

SAP Commerce(Accelerator) storefront의 `web/commonwebsrc/` 폴더에 있는 소스가 어디에서 왔는지, 그리고 그 도입 방식이 어디에 명시되어 있는지 정리한 문서입니다.

## 1. 결론

| 항목 | 내용 |
|---|---|
| 원본 소스 | `acceleratorstorefrontcommons` AddOn의 `commonweb/src` 폴더 |
| 원본 위치 | `/hybris/bin/modules/core-accelerator/acceleratorstorefrontcommons/commonweb/src` |
| 복사되는 위치 | `<storefront>/web/commonwebsrc/acceleratorstorefrontcommons/` (예: `yacceleratorstorefront/web/commonwebsrc/acceleratorstorefrontcommons`) |
| 복사 시점 | 빌드할 때 (`ant build` / `ant clean all`) |
| 복사 대상 | `acceleratorstorefrontcommons`에 의존하는 모든 확장 (web module이 있는 확장) |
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

## 4. 주의사항

- `commonwebsrc`는 **빌드 산출물(build generated)** 입니다. 여기서 직접 수정하면 다음 빌드에서 원본으로 덮어써집니다. git에서도 보통 ignore 대상입니다.
- 수정이 필요하면 원본(`acceleratorstorefrontcommons/commonweb/src`)을 바꾸지 말고, storefront나 커스텀 AddOn에서 상속·오버라이드합니다.
- web module이 있는 모든 의존 확장에 복사되므로, storefront가 아닌 확장이 `acceleratorstorefrontcommons`에 불필요하게 의존하면 빌드·기동 시간이 늘어납니다.
- 비슷하지만 다른 메커니즘: 일반 AddOn은 `acceleratoraddon/web/src`가 `web/addonsrc/<addon명>`으로 복사되며, `ant addoninstall`로 등록합니다.
- `acceleratorstorefrontcommons`는 **2205부터 deprecated** 입니다(Accelerator UI deprecation). Composable Storefront로 마이그레이션할 때 이 공통 웹 코드는 이관 대상이 아닙니다.

## 5. 근거 문서

### SAP 공식 문서

- **acceleratorstorefrontcommons AddOn** (Accelerators, Version 2205) — `commonweb Folder`, `Installation` 절
  https://help.sap.com/docs/SAP_COMMERCE/4c33bf189ab9409e84e589295c36d96e/8abe0978866910149e909bc3753ba6ef.html?locale=en-US
- **Extensions and AddOns** (확장 목록: acceleratorstorefrontcommons의 설명과 deprecated 버전 2205)
  https://help.sap.com/docs/SAP_COMMERCE/c5613bd3cc9942efb74d017b40eb0892/8bc0c14886691014a0d4f274a720596f.html
- **Deprecation Status**
  https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/8bb15ed586691014a948d1553f4947cf.html

### 참고 (비공식)

- hybrismart — Learning by Examples: SAP Hybris OOTB Extensions and what is inside. Part 1. (commonweb 폴더는 빌드 시 처리된다는 설명)
  https://hybrismart.com/2018/05/12/learning-by-examples-sap-hybris-ootb-extensions-and-what-is-inside-part-1/
- Hybris start up optimizations (commonweb이 web module이 있는 모든 의존 확장에 복사된다는 설명과 그로 인한 빌드·기동 시간 영향)
  http://clutcher.dev/post/hybris/hybris_start_up_optimizations/
