@REM ----------------------------------------------------------------------------
@REM Maven Wrapper startup batch script
@REM ----------------------------------------------------------------------------

@REM Begin all REM:/sym lines of code with @
@setlocal

@set WRAPPER_JAR="%~dp0\.mvn\wrapper\maven-wrapper.jar"
@set WRAPPER_PROPERTIES="%~dp0\.mvn\wrapper\maven-wrapper.properties"

@FOR /F "usebackq tokens=1,2 delims==" %%A IN (%WRAPPER_PROPERTIES%) DO (
    @IF "%%A"=="distributionUrl" SET MAVEN_DIST_URL=%%B
)

@set MAVEN_PROJECTBASEDIR=%~dp0
@set MAVEN_CMD_LINE_ARGS=%*

@REM Find java.exe
@if defined JAVA_HOME goto findJavaFromJavaHome
@set JAVA_EXE=java.exe
@goto execute

:findJavaFromJavaHome
@set JAVA_HOME=%JAVA_HOME:"=%
@set JAVA_EXE=%JAVA_HOME%\bin\java.exe

:execute
@"%JAVA_EXE%" %JVM_CONFIG_MAVEN_PROPS% ^
  -jar %WRAPPER_JAR% ^
  %MAVEN_CMD_LINE_ARGS%

@endlocal
