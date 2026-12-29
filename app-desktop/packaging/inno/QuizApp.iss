#ifndef MyAppVersion
  #define MyAppVersion "1.2.2"
#endif

[Setup]
AppId={{1650F090-C529-3C44-B9D9-2BFD2F3E3F01}}
AppName=静心刷题 (PeachQuiz)
AppVersion={#MyAppVersion}
AppVerName=静心刷题 {#MyAppVersion}
AppPublisher=PeachQuiz
AppPublisherURL=https://github.com/Ashlender2/PeachQuiz
AppSupportURL=https://github.com/Ashlender2/PeachQuiz
DefaultDirName={autopf}\QuizApp
DefaultGroupName=静心刷题 (PeachQuiz)
AllowNoIcons=yes
PrivilegesRequired=admin
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
CloseApplications=yes
UsePreviousAppDir=yes
UsePreviousTasks=yes
UninstallDisplayIcon={app}\QuizApp.exe
UninstallDisplayName=静心刷题 (PeachQuiz)
OutputDir=..\..\..\dist
OutputBaseFilename=QuizApp-{#MyAppVersion}-Setup
Compression=lzma2/max
SolidCompression=yes
WizardStyle=modern

[Languages]
Name: "chinesesimplified"; MessagesFile: "compiler:Languages\ChineseSimplified.isl"

[Tasks]
Name: "desktopicon"; Description: "创建桌面快捷方式"; GroupDescription: "附加任务："

[InstallDelete]
; 覆盖升级前清空旧版程序与运行时目录，彻底杜绝旧 JAR 残留
Type: filesandordirs; Name: "{app}\app"
Type: filesandordirs; Name: "{app}\runtime"
Type: files; Name: "{app}\QuizApp.exe"

[Files]
Source: "..\..\target\app-image\QuizApp\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{group}\静心刷题"; Filename: "{app}\QuizApp.exe"
Name: "{group}\卸载 静心刷题"; Filename: "{uninstallexe}"
Name: "{autodesktop}\静心刷题"; Filename: "{app}\QuizApp.exe"; Tasks: desktopicon

[Run]
Filename: "{app}\QuizApp.exe"; Description: "立即启动 静心刷题"; Flags: nowait postinstall skipifsilent

[Code]
procedure UninstallLegacyMsiFromRoot(RootKey: Integer);
var
  UninstallPath, FullKey, KeyName, DisplayName, UninstStr: string;
  Subkeys: TArrayOfString;
  I, ResultCode: Integer;
begin
  UninstallPath := 'SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall';
  if not RegGetSubkeyNames(RootKey, UninstallPath, Subkeys) then
    Exit;

  for I := 0 to GetArrayLength(Subkeys) - 1 do
  begin
    KeyName := Subkeys[I];
    // 仅匹配 MSI 的 {GUID} 键，自动跳过 Inno Setup 的 {...}_is1
    if (Length(KeyName) > 2) and (KeyName[1] = '{') and (KeyName[Length(KeyName)] = '}') then
    begin
      FullKey := UninstallPath + '\' + KeyName;
      DisplayName := '';
      UninstStr := '';
      if RegQueryStringValue(RootKey, FullKey, 'DisplayName', DisplayName) and
         RegQueryStringValue(RootKey, FullKey, 'UninstallString', UninstStr) then
      begin
        if (DisplayName = 'QuizApp') and (Pos('msiexec', Lowercase(UninstStr)) > 0) then
        begin
          Exec(ExpandConstant('{sys}\msiexec.exe'),
               '/x ' + KeyName + ' /qn /norestart',
               '', SW_HIDE, ewWaitUntilTerminated, ResultCode);
        end;
      end;
    end;
  end;
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
begin
  // 安装前静默清理历史遗留的 MSI 版本（同时兼容 perMachine 与 perUser）
  UninstallLegacyMsiFromRoot(HKLM);
  UninstallLegacyMsiFromRoot(HKCU);
  Result := '';
end;

procedure CurUninstallStepChanged(CurUninstallStep: TUninstallStep);
var
  DataDir: string;
begin
  if (CurUninstallStep = usPostUninstall) and (not UninstallSilent) then
  begin
    DataDir := ExpandConstant('{%USERPROFILE}\.quiz-app');
    if DirExists(DataDir) then
    begin
      if MsgBox('是否同时删除本地题库与刷题记录？' + #13#10 + DataDir + #13#10#13#10 +
                '选择「否」将保留本地数据，方便下次重装后继续使用。',
                mbConfirmation, MB_YESNO or MB_DEFBUTTON2) = IDYES then
      begin
        DelTree(DataDir, True, True, True);
      end;
    end;
  end;
end;
