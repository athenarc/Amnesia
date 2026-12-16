; What Amnesia adds to the installer that electron-builder makes for Windows (Amnesia-Setup-<version>.exe).
; The .msi has none of this: Windows Installer runs no code of ours. Found testing 2.1.0-rc.2 on Windows:
;
;  - After installing, Amnesia did not start. The installer asked Explorer to open the shortcut of the Start menu, and
;    on the test computer Explorer ignored that for every shortcut in the Start menu. The program itself is started.
;  - The installer kept a copy of itself (about 200 MB) in %LOCALAPPDATA%\amnesia-desktop-updater, for automatic
;    updates. Amnesia has none (it never connects to an update server), and the copy stayed after uninstalling.
;  - Working copies of datasets that a crash of Amnesia left in <home>\amnesiaResults stayed after uninstalling.
;    Amnesia removes them when it closes and when it starts; after an uninstall it never starts again.
;
; No LogicLib inside the functions: this file is read before the scripts of electron-builder include it.

!macro amnesiaWorkingCopies PREFIX
  ; Removes the folders of sessions: <home>\amnesiaResults\<32 hexadecimal digits>, and the folder if it is then
  ; empty. Anything else in it is not Amnesia's and stays.
  Function ${PREFIX}amnesiaRemoveWorkingCopies
    Push $R4
    Push $R5
    Push $R6
    Push $R7
    Push $R8
    Push $R9
    FindFirst $R5 $R6 "$PROFILE\amnesiaResults\*"
    amnesia_next_folder:
      StrCmp $R6 "" amnesia_no_more
      StrLen $R7 $R6
      IntCmp $R7 32 0 amnesia_skip amnesia_skip
      IfFileExists "$PROFILE\amnesiaResults\$R6\*" 0 amnesia_skip
      StrCpy $R7 0
      amnesia_next_digit:
        StrCpy $R8 $R6 1 $R7
        StrCmp $R8 "" amnesia_remove
        StrCpy $R9 0
        amnesia_next_hex:
          StrCpy $R4 "0123456789ABCDEF" 1 $R9
          StrCmp $R4 "" amnesia_skip
          StrCmpS $R4 $R8 amnesia_is_hex
          IntOp $R9 $R9 + 1
          Goto amnesia_next_hex
        amnesia_is_hex:
          IntOp $R7 $R7 + 1
          Goto amnesia_next_digit
      amnesia_remove:
        RMDir /r "$PROFILE\amnesiaResults\$R6"
      amnesia_skip:
        FindNext $R5 $R6
        Goto amnesia_next_folder
    amnesia_no_more:
    FindClose $R5
    RMDir "$PROFILE\amnesiaResults"
    Pop $R9
    Pop $R8
    Pop $R7
    Pop $R6
    Pop $R5
    Pop $R4
  FunctionEnd
!macroend

!ifdef BUILD_UNINSTALLER
  !insertmacro amnesiaWorkingCopies "un."
!else
  !insertmacro amnesiaWorkingCopies ""
!endif

!macro customInstall
  StrCpy $launchLink "$INSTDIR\${APP_EXECUTABLE_FILENAME}"
  RMDir /r "$LOCALAPPDATA\${APP_PACKAGE_NAME}-updater"
  Call amnesiaRemoveWorkingCopies
!macroend

!macro customUnInstall
  ; Not when a new version is being installed over this one: then the installer of the new version does it.
  ${ifNot} ${isUpdated}
    RMDir /r "$LOCALAPPDATA\${APP_PACKAGE_NAME}-updater"
    Call un.amnesiaRemoveWorkingCopies
  ${endIf}
!macroend
