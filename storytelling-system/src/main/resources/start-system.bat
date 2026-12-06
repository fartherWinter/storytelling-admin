@echo off
echo ===============================================
echo  启动核心系统管理服务
echo ===============================================

cd /d %~dp0
cd ..\..\..\..

echo 当前目录: %cd%
echo 启动时间: %date% %time%
echo.

echo 正在启动核心系统管理服务...
java -jar -Dspring.profiles.active=dev storytelling-system-1.0.0.jar

if %errorlevel% neq 0 (
    echo 服务启动失败，错误代码: %errorlevel%
    pause
) else (
    echo 服务启动成功！
)

pause