@echo off
chcp 65001 >nul
cd /d "%~dp0"
echo.
echo === SaberLights: subir a GitHub ===
echo.

where git >nul 2>&1
if errorlevel 1 (
  echo No encuentro git. Instala Git for Windows: https://git-scm.com/download/win
  pause
  exit /b 1
)

if not exist ".git" (
  echo Preparando el repositorio local por primera vez...
  git init -b main
  git remote add origin https://jvinan-ec@github.com/jvinan-ec/SaberLights.git
  git fetch origin
  git reset origin/main
)

rem Usar siempre la cuenta jvinan-ec para este repositorio (no la de TortoiseGit)
git remote set-url origin https://jvinan-ec@github.com/jvinan-ec/SaberLights.git

git config user.name >nul 2>&1 || git config user.name "jvinan-ec"
git config user.email >nul 2>&1 || git config user.email "jvinan-ec@users.noreply.github.com"

git add -A
git diff --cached --quiet || git commit -m "Actualizacion de SaberLights"
git push origin main
if errorlevel 1 (
  echo.
  echo *** La subida ha fallado. Copia el mensaje de arriba y mandaselo a Claude. ***
) else (
  echo.
  echo Subido. GitHub esta compilando el APK: mira la pestana Actions del repositorio.
)
echo.
pause
