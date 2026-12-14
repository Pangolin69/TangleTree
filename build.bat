@echo off
rem Build TangleTree.jar with the JDK alone (Java 17 or newer).
cd /d %~dp0
if exist build\classes rmdir /s /q build\classes
mkdir build\classes
dir /s /b src\main\java\*.java > build\sources.txt
javac --release 17 -encoding UTF-8 -d build\classes @build\sources.txt || exit /b 1
xcopy /e /i /q src\main\resources build\classes >nul
echo Main-Class: fi.helsinki.tangletree.TangleTree> build\manifest.txt
jar cfm TangleTree.jar build\manifest.txt -C build\classes .
echo built TangleTree.jar
