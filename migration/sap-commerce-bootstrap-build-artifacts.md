# SAP Commerce bootstrap 디렉터리의 빌드 생성물과 공식 문서 근거

- 확인일: 2026-12-04
- 대상 경로: `{root}/hybris/bin/platform/bootstrap/`
- 대상 폴더: `bin`, `gensrc`, `modelclasses`

## 확인 결과

SAP 공식 문서에는 생성 위치와 파일 종류에 대한 설명이 있다. 다만 세 폴더의 전체 파일 목록과 파일별 생성 과정을 한곳에 정리한 문서는 이번 조사에서 확인하지 못했다.

`gensrc`와 `modelclasses`가 빌드 생성물을 담는 폴더라는 이해는 맞다. 반면 `bin` 안의 모든 JAR가 로컬 빌드로 새로 생기는지는 파일별로 확인해야 한다. 생성물의 저장 위치가 확인된 것과 폴더 자체가 최초로 생성되는 시점이 확인된 것은 구분해야 한다.

| 폴더 | 공식 자료에서 확인되는 내용 | 근거 |
| --- | --- | --- |
| `gensrc` | 타입 정의에 따른 `*Model.java` 소스가 생성된다. `*-beans.xml`로 정의한 Java Bean·DTO·Enum 소스도 이곳에 생성된다. | [Models][models], [Generating Beans and Enums][beans] |
| `modelclasses` | 생성 소스를 컴파일한 클래스가 저장되는 위치다. Bean·Enum 생성 문서에서도 생성된 Java 파일은 `gensrc`, 클래스는 `modelclasses`에 위치한다고 설명한다. | [Generating Beans and Enums][beans] |
| `bin` | SAP 공식 API 호환성 보고서에 `models.jar`, `ytomcat.jar`, `yant.jar`, `ybootstrap.jar`가 열거되어 있다. 이 자료는 파일의 존재를 보여 주며, 각각의 생성 시점까지 설명하지는 않는다. | [SAP API Compatibility Report, 2211.6][api-report] |

`bin`의 파일명은 특정 버전의 사례이며, 사용자 환경의 전체 파일 목록으로 확정한 것은 아니다. 2211.6 보고서의 비교 classpath에는 2211.5 경로가 포함되어 있다.

## 공식 문서의 설명

### Models

[Models][models]의 **Model Class Generation** 부분은 빌드 프레임워크가 타입별 Model 클래스와 설정 파일을 생성하며, Model의 생성 위치가 `bootstrap/gensrc`라고 명시한다.

타입명에 `Model` 접미사가 붙는 이름을 사용하며, 공식 문서의 예시는 `Product` 타입의 `ProductModel`이다. 실제 생성 대상은 구성된 extension의 타입 정의와 Model 생성 설정에 따라 달라진다.

### Generating Beans and Enums

[Generating Beans and Enums][beans]의 생성 실행 부분은 다음 내용을 설명한다.

- Java Bean 생성은 빌드 과정에 연결되어 Model 생성 직후 실행된다.
- `ant all`을 통해 생성 과정을 실행할 수 있다.
- 생성된 Java 파일의 위치는 `<HYBRIS_BIN_DIR>/platform/bootstrap/gensrc`이다.
- 생성된 클래스의 위치는 `<HYBRIS_BIN_DIR>/platform/bootstrap/modelclasses`이다.
- `beans.xml`의 변경이나 신규 생성 여부에 따라 생성 과정이 최적화된다.

연결한 페이지는 SAP Help Portal의 중국어 페이지다. 영문 문서명은 **Generating Beans and Enums**이며, 페이지의 언어 선택을 통해 영문 문서를 확인할 수 있다.

### bootstrap/gensrc와 extension별 gensrc의 차이

SAP의 [items.xml 문서][items]는 다음 두 위치를 구분한다.

| 생성 대상 | 생성 위치 |
| --- | --- |
| ServiceLayer의 `*Model.java` | `platform/bootstrap/gensrc` |
| Jalo Layer의 `Generated*.java` | 해당 extension의 `gensrc` |

따라서 extension 내부의 `gensrc`에서 생성되는 파일을 모두 `bootstrap/gensrc`의 생성물로 보아서는 안 된다.

## 실제 생성 파일을 확정하는 방법

공식 문서로 폴더의 역할과 대표적인 파일 종류는 확인할 수 있다. 실제 환경에서 어떤 파일이 어디에서 만들어지는지까지 확정하려면 다음 자료를 함께 분석해야 한다.

1. **동일 버전의 원본 배포 ZIP**: 빌드 전부터 포함된 파일인지 확인한다.
2. **`platform/build.xml`과 연결된 Ant XML**: 생성·컴파일·복사·JAR 패키징 대상을 확인한다.
3. **빌드 로그와 빌드 전후 파일 목록**: 실제 실행 결과를 확인한다.

일반 빌드 로그에는 개별 파일명이 모두 나오지 않을 수 있다. 따라서 Ant 스크립트와 빌드 전후 파일 목록 비교를 병행하는 것이 정확하다. 특히 `bin`의 JAR별로 원본 배포 파일, 빌드 중 복사된 파일, 빌드로 생성된 파일을 구분해야 한다.

이 문서는 공식 자료 조사 결과를 정리한 것이며, 실제 설치본의 파일 목록, Ant 스크립트 또는 빌드 로그를 분석해 생성 경로를 확정한 결과는 아니다. 또한 확인한 문서는 SAP Commerce 2205 및 Commerce Cloud 2211 계열 자료이므로, 실제 사용 버전에 적용할 때는 해당 버전의 스크립트와 파일을 대조해야 한다.

[models]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/aa417173fe4a4ba5a473c93eb730a417/8c146aa686691014bbf6fe76a708ece2.html
[beans]: https://help.sap.com/docs/SAP_COMMERCE/d0224eca81e249cb821f2cdf45a82ace/8bc53579866910149472ccbef0222ec5.html?locale=zh-CN
[items]: https://help.sap.com/docs/SAP_COMMERCE/d0224eca81e249cb821f2cdf45a82ace/8bffa9cc86691014bb70ac2d012708bc.html
[api-report]: https://help.sap.com/doc/6ea494bf073c4ebfa63e6b14b6f0cd16/2211.6/en-US/API_Compatibility_Report.html
