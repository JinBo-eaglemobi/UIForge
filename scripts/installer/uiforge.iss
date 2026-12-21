; UIForge Inno Setup Script
; Script generated for UIForge Desktop Application

#ifndef AppVersion
#define AppVersion "1.0.0"
#endif

[Setup]
AppId={{8F6A4C2E-3B7D-4E91-A5C0-7D2E9B1F4A88}}
AppName=UIForge
AppVersion={#AppVersion}
AppPublisher=UIForge Team
DefaultDirName={autopf}\UIForge
DefaultGroupName=UIForge
PrivilegesRequired=admin
OutputDir=..\..\desktopApp\build\compose\binaries\main\inno
OutputBaseFilename=UIForge-Setup-{#AppVersion}
Compression=lzma2
SolidCompression=yes
WizardStyle=modern
CloseApplications=yes
RestartApplications=no
UninstallDisplayIcon={app}\UIForge.exe
ShowLanguageDialog=auto

[Languages]
Name: "chinesesimp"; MessagesFile: "ChineseSimplified.isl"
Name: "english"; MessagesFile: "compiler:Default.isl"

[CustomMessages]
chinesesimp.TaskInitVmOptions=初始化默认 JVM 内存配置（仅在 ~/.uiforge/app.vmoptions 不存在时创建）
english.TaskInitVmOptions=Initialize default JVM memory config (~/.uiforge/app.vmoptions if absent)
chinesesimp.TaskAutoStart=开机自动启动 UIForge（通过高权限计划任务）
english.TaskAutoStart=Launch UIForge automatically at Windows startup
chinesesimp.GroupConfig=附加配置:
english.GroupConfig=Configuration:

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"
Name: "autostart"; Description: "{cm:TaskAutoStart}"; GroupDescription: "{cm:GroupConfig}"; Flags: unchecked
Name: "initvmoptions"; Description: "{cm:TaskInitVmOptions}"; GroupDescription: "{cm:GroupConfig}"

[Files]
Source: "..\..\desktopApp\build\compose\binaries\main\app\UIForge\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{group}\UIForge"; Filename: "{app}\UIForge.exe"
Name: "{autodesktop}\UIForge"; Filename: "{app}\UIForge.exe"; Tasks: desktopicon

[Run]
Filename: "{app}\UIForge.exe"; Description: "{cm:LaunchProgram,UIForge}"; Flags: nowait postinstall skipifsilent
Filename: "{app}\UIForge.exe"; Flags: nowait; Check: WizardSilent
Filename: "schtasks.exe"; Parameters: "/Create /TN ""UIForge_AutoStart"" /TR ""\""{app}\UIForge.exe\"""" /SC ONLOGON /RL HIGHEST /F"; Flags: runhidden; Tasks: autostart

[UninstallRun]
Filename: "schtasks.exe"; Parameters: "/Delete /TN ""UIForge_AutoStart"" /F"; Flags: runhidden; RunOnceId: "RemoveAutoStartTask"

[Code]
procedure CurStepChanged(CurStep: TSetupStep);
var
  ConfigDir: String;
  VmOptionsFile: String;
  Lines: TArrayOfString;
begin
  if (CurStep = ssPostInstall) and WizardIsTaskSelected('initvmoptions') then
  begin
    ConfigDir := ExpandConstant('{%USERPROFILE}\.uiforge');
    VmOptionsFile := ConfigDir + '\app.vmoptions';
    if not DirExists(ConfigDir) then
    begin
      CreateDir(ConfigDir);
    end;
    if not FileExists(VmOptionsFile) then
    begin
      SetArrayLength(Lines, 2);
      Lines[0] := '-Xmx2G';
      Lines[1] := '-Xms512M';
      SaveStringsToFile(VmOptionsFile, Lines, False);
    end;
  end;
end;
