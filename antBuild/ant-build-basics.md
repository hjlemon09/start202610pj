# Ant 빌드 기본

Apache Ant(이하 Ant)는 Java 프로젝트를 빌드하기 위한 도구다. XML 파일(`build.xml`)에 "무엇을, 어떤 순서로 실행할지"를 적어 두면, Ant가 그 내용대로 컴파일, 복사, 패키징 같은 작업을 실행한다.

SAP Commerce(hybris)도 플랫폼 빌드에 Ant를 사용하므로, 마지막 절에서 SAP Commerce에서 자주 쓰는 명령을 함께 정리한다.

---

## 1. Ant의 특징

| 항목 | 내용 |
|---|---|
| 설정 파일 | `build.xml` (XML 형식) |
| 실행 방식 | 절차형. 실행할 작업(task)을 순서대로 직접 적는다 |
| 의존 라이브러리 관리 | Ant 자체에는 없다. 필요하면 Apache Ivy 등을 함께 쓴다 |
| 디렉터리 규칙 | 정해진 규칙이 없다. 소스, 출력 위치를 모두 직접 지정한다 |
| 비교 | Maven, Gradle은 "규칙(convention)" 기반, Ant는 "직접 기술" 기반 |

자유도가 높은 대신, 빌드 파일에 모든 것을 써야 하므로 파일이 길어지기 쉽다.

---

## 2. 기본 구성 요소

`build.xml`은 다음 네 가지로 구성된다.

### 2.1 project

빌드 파일의 최상위 요소. 파일당 하나만 있다.

```xml
<project name="sample" default="jar" basedir=".">
    ...
</project>
```

- `name`: 프로젝트 이름
- `default`: 타깃을 지정하지 않고 `ant`만 실행했을 때 실행할 타깃
- `basedir`: 상대 경로의 기준 디렉터리

### 2.2 target

실행 단위. `ant <타깃명>`으로 실행한다.

```xml
<target name="compile" depends="init">
    ...
</target>
```

- `depends`: 먼저 실행할 타깃. 쉼표로 여러 개 지정할 수 있다
- 같은 빌드 안에서 하나의 타깃은 한 번만 실행된다 (여러 타깃이 같은 타깃에 의존해도 한 번)
- `if` / `unless`: 특정 property가 정의되어 있을 때(없을 때)만 실행

### 2.3 task

타깃 안에서 실제로 실행되는 작업. Ant에 기본으로 들어 있는 주요 task는 다음과 같다.

| task | 용도 |
|---|---|
| `<javac>` | Java 소스 컴파일 |
| `<java>` | Java 클래스 실행 |
| `<jar>` / `<war>` / `<zip>` | 아카이브 생성 |
| `<copy>` / `<move>` / `<delete>` | 파일 복사, 이동, 삭제 |
| `<mkdir>` | 디렉터리 생성 |
| `<echo>` | 메시지 출력 |
| `<exec>` | OS 명령 실행 |
| `<junit>` | JUnit 테스트 실행 |
| `<property>` | 값 정의 |
| `<ant>` / `<antcall>` | 다른 빌드 파일 / 다른 타깃 호출 |

### 2.4 property

빌드 안에서 쓰는 값(변수). `${이름}`으로 참조한다.

```xml
<property name="src.dir"   value="src"/>
<property name="build.dir" value="build"/>
<property file="build.properties"/>   <!-- 외부 파일에서 읽기 -->
```

주의할 점: **property는 한 번 정해지면 바뀌지 않는다(immutable).** 같은 이름으로 다시 정의해도 처음 값이 유지된다. 그래서 명령줄의 `-D` 옵션이나 먼저 읽은 properties 파일의 값이 build.xml 안의 기본값보다 우선한다.

### 2.5 path (클래스패스)

여러 jar나 디렉터리를 묶어서 클래스패스로 쓴다.

```xml
<path id="compile.classpath">
    <fileset dir="lib" includes="**/*.jar"/>
</path>

<javac srcdir="${src.dir}" destdir="${classes.dir}" classpathref="compile.classpath"/>
```

---

## 3. 간단한 build.xml 예

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project name="sample" default="jar" basedir=".">

    <!-- 값 정의 -->
    <property name="src.dir"     value="src"/>
    <property name="lib.dir"     value="lib"/>
    <property name="build.dir"   value="build"/>
    <property name="classes.dir" value="${build.dir}/classes"/>
    <property name="dist.dir"    value="dist"/>
    <property name="main.class"  value="com.example.Main"/>

    <path id="compile.classpath">
        <fileset dir="${lib.dir}" includes="**/*.jar" erroronmissingdir="false"/>
    </path>

    <!-- 출력 디렉터리 삭제 -->
    <target name="clean">
        <delete dir="${build.dir}"/>
        <delete dir="${dist.dir}"/>
    </target>

    <!-- 출력 디렉터리 생성 -->
    <target name="init">
        <mkdir dir="${classes.dir}"/>
        <mkdir dir="${dist.dir}"/>
    </target>

    <!-- 컴파일 -->
    <target name="compile" depends="init">
        <javac srcdir="${src.dir}" destdir="${classes.dir}"
               classpathref="compile.classpath"
               encoding="UTF-8" includeantruntime="false"/>
        <!-- 소스 폴더의 설정 파일도 함께 복사 -->
        <copy todir="${classes.dir}">
            <fileset dir="${src.dir}" excludes="**/*.java"/>
        </copy>
    </target>

    <!-- jar 생성 -->
    <target name="jar" depends="compile">
        <jar destfile="${dist.dir}/${ant.project.name}.jar" basedir="${classes.dir}">
            <manifest>
                <attribute name="Main-Class" value="${main.class}"/>
            </manifest>
        </jar>
    </target>

    <!-- 실행 -->
    <target name="run" depends="jar">
        <java jar="${dist.dir}/${ant.project.name}.jar" fork="true"/>
    </target>

</project>
```

`ant run`을 실행하면 의존 관계를 따라 다음 순서로 실행된다.

```
init → compile → jar → run
```

`clean`은 어느 타깃도 의존하지 않으므로, 필요할 때 `ant clean jar`처럼 직접 함께 지정한다.

---

## 4. 실행 방법

### 4.1 설치 확인

Ant는 Java(JDK)가 있어야 동작한다.

```powershell
java -version
```

```powershell
ant -version
```

`ant`를 찾지 못하면 Ant를 받아 압축을 풀고, 환경 변수 `ANT_HOME`을 설정한 뒤 `%ANT_HOME%\bin`을 `PATH`에 추가한다. `JAVA_HOME`도 JDK 위치로 설정해 둔다.

### 4.2 자주 쓰는 명령

| 명령 | 의미 |
|---|---|
| `ant` | default 타깃 실행 |
| `ant compile` | 지정한 타깃 실행 |
| `ant clean jar` | 여러 타깃을 왼쪽부터 순서대로 실행 |
| `ant -f other.xml` | `build.xml`이 아닌 다른 파일 사용 |
| `ant -p` | 설명(`description`)이 붙은 타깃 목록 표시 |
| `ant -Dname=value` | property 값을 명령줄에서 지정 (build.xml의 값보다 우선) |
| `ant -v` / `ant -d` | 상세 로그 / 디버그 로그 |
| `ant -k` | 실패한 타깃이 있어도 의존하지 않는 다른 타깃은 계속 실행 |

### 4.3 실행 결과 읽는 법

```
Buildfile: C:\work\sample\build.xml

init:
    [mkdir] Created dir: C:\work\sample\build\classes

compile:
    [javac] Compiling 3 source files to C:\work\sample\build\classes

jar:
      [jar] Building jar: C:\work\sample\dist\sample.jar

BUILD SUCCESSFUL
Total time: 2 seconds
```

- `타깃명:` 줄이 실행 중인 타깃
- `[task명]` 이 해당 타깃 안에서 실행된 task
- 마지막 줄이 `BUILD SUCCESSFUL` 또는 `BUILD FAILED`. 실패하면 바로 위에 원인(파일 경로와 줄 번호)이 나온다

---

## 5. 자주 만나는 문제

| 증상 | 확인할 것 |
|---|---|
| `'ant'은(는) 내부 또는 외부 명령...` | `ANT_HOME`, `PATH` 설정 |
| `Unable to find a javac compiler` | `JAVA_HOME`이 JRE가 아니라 JDK를 가리키는지 |
| `package xxx does not exist` | 클래스패스(`path`, `classpathref`)에 필요한 jar가 들어 있는지 |
| 한글 주석에서 `unmappable character` | `<javac encoding="UTF-8">` 지정 |
| property 값을 바꿨는데 반영되지 않음 | 같은 이름이 먼저 정의되어 있지 않은지 (property는 처음 값이 유지됨) |
| 수정했는데 이전 결과가 나옴 | `ant clean` 후 다시 빌드 |

---

## 6. SAP Commerce에서의 Ant

SAP Commerce는 플랫폼에 포함된 Ant로 빌드한다. 직접 `build.xml`을 작성하기보다, 플랫폼이 제공하는 타깃을 실행하는 경우가 대부분이다.

### 6.1 실행 전 준비

`hybris/bin/platform` 디렉터리에서 환경 설정 스크립트를 먼저 실행한다. 이 스크립트가 플랫폼에 포함된 Ant를 PATH에 넣는다.

```powershell
cd hybris\bin\platform
```

```powershell
.\setantenv.bat
```

(Linux/macOS에서는 `. ./setantenv.sh`)

### 6.2 자주 쓰는 타깃

| 명령 | 의미 |
|---|---|
| `ant clean all` | 이전 빌드 결과를 지우고 전체 다시 빌드 |
| `ant all` | 전체 빌드 (변경분 중심) |
| `ant build` | 컴파일 중심 빌드 |
| `ant initialize` | DB를 초기화하고 타입 시스템, 데이터 생성 (**기존 데이터 삭제**) |
| `ant updatesystem` | 기존 데이터를 유지한 채 타입 시스템 갱신 |
| `ant customize` | `config/customize` 아래 파일을 플랫폼에 덮어쓰기 |
| `ant extgen` | 템플릿으로 새 extension 생성 |
| `ant modulegen` | 템플릿으로 여러 extension 묶음(모듈) 생성 |
| `ant addoninstall -Daddonnames=... -DaddonStorefront.<storefronttemplate>=...` | AddOn을 storefront extension에 설치 |
| `ant production` | 배포용 패키지 생성 |
| `ant unittests` / `ant alltests` | 테스트 실행 |

### 6.3 빌드에 관련된 주요 파일

| 파일 | 역할 |
|---|---|
| `config/localextensions.xml` | 빌드에 포함할 extension 목록 |
| `config/local.properties` | 환경별 설정값 (플랫폼 기본값을 덮어씀) |
| `<extension>/extensioninfo.xml` | extension 이름과 의존 extension(`requires-extension`) |
| `<extension>/buildcallbacks.xml` | extension별 빌드 전후 처리를 Ant 매크로로 추가 |
| `<extension>/build.xml` | extension 단위 빌드 파일 (보통 플랫폼 공통 빌드를 불러옴) |

`extensioninfo.xml`의 의존 관계에 따라 extension이 빌드되는 순서가 정해진다. 그래서 extension을 추가하거나 빼면 `localextensions.xml`과 각 `extensioninfo.xml`을 함께 확인해야 한다.

### 6.4 일반 Ant와 다른 점

- 타깃 대부분이 플랫폼에 이미 정의되어 있으며, 직접 수정하지 않고 `buildcallbacks.xml`로 처리를 추가한다
- 빌드 대상은 `localextensions.xml`과 의존 관계로 자동으로 정해진다
- 빌드 과정에서 `items.xml`을 읽어 모델 클래스 등의 소스가 생성된 뒤 컴파일된다
- `initialize`, `updatesystem`처럼 DB에 영향을 주는 타깃이 있으므로 실행 전에 대상 환경을 확인한다

---

## 7. 정리

- `build.xml` = project 하나 + 여러 target
- target 안에 task를 적고, `depends`로 실행 순서를 정한다
- property는 처음 정한 값이 유지되며 `-D`로 밖에서 덮어쓸 수 있다
- 실행은 `ant <타깃명>`, 타깃 목록은 `ant -p`
- SAP Commerce에서는 `setantenv` 후 `ant clean all`이 기본이며, extension 구성은 `localextensions.xml`과 `extensioninfo.xml`로 정해진다
