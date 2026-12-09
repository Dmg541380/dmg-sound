; Instalador de DMG Sound PC.
;
; Se compila con makensis (nativo en Linux, sin wine). electron-builder solo se
; usa para empaquetar la app; el instalador se arma aquí para poder generarlo
; desde cualquier sistema.
;
;   makensis -DSRC=<carpeta win-unpacked> -DOUTFILE=<ruta del exe> installer.nsi

Unicode true
SetCompressor /SOLID lzma
SetCompressorDictSize 64

!include "MUI2.nsh"
!include "FileFunc.nsh"

!define APP      "DMG Sound"
!define VERSION  "1.5.0"
!define PUBLISHER "Diego Garcia"
!define EXE      "DMG Sound.exe"
!define KEY      "Software\Microsoft\Windows\CurrentVersion\Uninstall\DMGSoundPC"

Name "${APP} ${VERSION}"
OutFile "${OUTFILE}"
InstallDir "$LOCALAPPDATA\Programs\DMG Sound"
InstallDirRegKey HKCU "Software\DMGSoundPC" "InstallDir"
RequestExecutionLevel user          ; se instala para el usuario: sin pedir administrador
ShowInstDetails show
ShowUninstDetails show
BrandingText "${APP} ${VERSION} - ${PUBLISHER}"

VIProductVersion "1.5.0.0"
VIAddVersionKey "ProductName" "${APP}"
VIAddVersionKey "FileDescription" "Instalador de ${APP}"
VIAddVersionKey "FileVersion" "${VERSION}"
VIAddVersionKey "ProductVersion" "${VERSION}"
VIAddVersionKey "CompanyName" "${PUBLISHER}"
VIAddVersionKey "LegalCopyright" "${PUBLISHER} - MIT"

!define MUI_ICON "${NSISDIR}/Contrib/Graphics/Icons/modern-install.ico"
!define MUI_UNICON "${NSISDIR}/Contrib/Graphics/Icons/modern-uninstall.ico"
!define MUI_ABORTWARNING
!define MUI_FINISHPAGE_RUN "$INSTDIR\${EXE}"
!define MUI_FINISHPAGE_RUN_TEXT "Abrir ${APP}"
!define MUI_WELCOMEPAGE_TITLE "${APP} para PC"
!define MUI_WELCOMEPAGE_TEXT "Reproductor de musica con el motor de sonido DMG y YouTube Music.$\r$\n$\r$\nSe instalara solo para tu usuario, sin pedir permisos de administrador."

!insertmacro MUI_PAGE_WELCOME
!insertmacro MUI_PAGE_DIRECTORY
!insertmacro MUI_PAGE_INSTFILES
!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_LANGUAGE "Spanish"

Section "DMG Sound" SecApp
  SectionIn RO
  SetOutPath "$INSTDIR"
  File /r "${SRC}\*.*"

  CreateShortCut "$SMPROGRAMS\${APP}.lnk" "$INSTDIR\${EXE}" "" "$INSTDIR\${EXE}" 0
  CreateShortCut "$DESKTOP\${APP}.lnk" "$INSTDIR\${EXE}" "" "$INSTDIR\${EXE}" 0

  WriteRegStr HKCU "Software\DMGSoundPC" "InstallDir" "$INSTDIR"
  WriteUninstaller "$INSTDIR\Desinstalar ${APP}.exe"

  ; para que aparezca en Configuracion > Aplicaciones
  WriteRegStr HKCU "${KEY}" "DisplayName" "${APP}"
  WriteRegStr HKCU "${KEY}" "DisplayVersion" "${VERSION}"
  WriteRegStr HKCU "${KEY}" "Publisher" "${PUBLISHER}"
  WriteRegStr HKCU "${KEY}" "DisplayIcon" "$INSTDIR\${EXE}"
  WriteRegStr HKCU "${KEY}" "InstallLocation" "$INSTDIR"
  WriteRegStr HKCU "${KEY}" "UninstallString" '"$INSTDIR\Desinstalar ${APP}.exe"'
  WriteRegStr HKCU "${KEY}" "QuietUninstallString" '"$INSTDIR\Desinstalar ${APP}.exe" /S'
  WriteRegDWORD HKCU "${KEY}" "NoModify" 1
  WriteRegDWORD HKCU "${KEY}" "NoRepair" 1
  ${GetSize} "$INSTDIR" "/S=0K" $0 $1 $2
  IntFmt $0 "0x%08X" $0
  WriteRegDWORD HKCU "${KEY}" "EstimatedSize" "$0"
SectionEnd

Section "Uninstall"
  Delete "$SMPROGRAMS\${APP}.lnk"
  Delete "$DESKTOP\${APP}.lnk"
  RMDir /r "$INSTDIR"
  DeleteRegKey HKCU "${KEY}"
  DeleteRegKey HKCU "Software\DMGSoundPC"
SectionEnd
