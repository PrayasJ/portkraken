/* Runs Valve's own Steam core (steamclient64.dll) without Steam's windows: signs in with the player's account,
 * checks that the game is theirs, and starts it beside the running core. Part of PortKraken, GPL-3.0.
 *
 *   steam.exe "Z:\game\game.exe" its options
 *
 * helper.cfg in the current folder has a line each for: this folder, the account's name, its token, its number, the
 * game's number, and the places of the calls in the core's tables (pc-steam.json). Two lines more for each installer
 * the game needs first: the file that shows it is installed, and its command line. It is deleted once read.
 * What happened goes to helper.log, one line each; SteamHelper.kt reads it. */
typedef unsigned long long u64; typedef unsigned int u32; typedef unsigned short u16; typedef unsigned char u8; typedef void *H;
#define API __declspec(dllimport)
API H LoadLibraryExA(const char*,H,u32); API H GetProcAddress(H,const char*); API u32 GetLastError(void); API void Sleep(u32); API void ExitProcess(u32);
API u32 GetCurrentProcessId(void); API int SetEnvironmentVariableA(const char*,const char*); API u16 *GetCommandLineW(void);
API H CreateFileA(const char*,u32,u32,H,u32,u32,H); API int ReadFile(H,void*,u32,u32*,H); API int WriteFile(H,const void*,u32,u32*,H); API int CloseHandle(H); API int DeleteFileA(const char*);
API int SetDllDirectoryA(const char*); API u32 GetFileAttributesA(const char*); API int MultiByteToWideChar(u32,u32,const char*,int,u16*,int); API int CreateProcessW(const u16*,u16*,H,H,int,u32,H,const u16*,H,H); API u32 WaitForSingleObject(H,u32); API int GetExitCodeProcess(H,u32*);
API H CreateJobObjectW(H,const u16*); API int SetInformationJobObject(H,int,void*,u32); API int AssignProcessToJobObject(H,H); API int QueryInformationJobObject(H,int,void*,u32,u32*); API u32 ResumeThread(H);
API long RegCreateKeyExA(H,const char*,u32,char*,u32,u32,H,H*,u32*); API long RegSetValueExA(H,const char*,u32,u32,const void*,u32); API long RegCloseKey(H); API long RegFlushKey(H);
int _fltused = 1;
void *memset(void *p, int c, u64 n) { volatile u8 *b = p; while (n--) *b++ = (u8)c; return p; }

static H out;
static u64 len(const char *s) { u64 n = 0; while (s[n]) n++; return n; }
static void say(const char *s) { u32 w; WriteFile(out, s, (u32)len(s), &w, 0); }
static void num(const char *what, u64 v) { char b[24]; int i = 23; b[i] = 0; b[--i] = '\n'; do b[--i] = '0' + v % 10; while (v /= 10); say(what); say(b + i); }
static void end(const char *why, u32 code) { say(why); ExitProcess(code); }
static u64 parse(const char *s) { u64 v = 0; while (*s >= '0' && *s <= '9') v = v * 10 + (*s++ - '0'); return v; }
static char text[16384]; static char *at = text;
static char *line(void) { char *s = at; while (*at && *at != '\n') at++; if (*at) *at++ = 0; return s; }
static void reg(H k, const char *name, const char *v) { RegSetValueExA(k, name, 0, 1, v, (u32)len(v) + 1); }
static void regn(H k, const char *name, u32 v) { RegSetValueExA(k, name, 0, 4, &v, 4); }
static char *in(const char *dir, const char *name) { static char p[2048]; char *d = p, *e = p + sizeof p - 1; while (*dir && d < e) *d++ = *dir++; while (*name && d < e) *d++ = *name++; *d = 0; return p; }
#define CALL(o, n, T) ((T)((*(void ***)(o))[n]))
#define STEP 50 /* ms */
#define SECONDS(n) ((n) * 1000 / STEP)

/* The game's own command line: what follows this program's name. */
static u16 *rest(void) {
    u16 *c = GetCommandLineW();
    if (*c == '"') { c++; while (*c && *c != '"') c++; if (*c) c++; } else while (*c && *c != ' ') c++;
    while (*c == ' ') c++;
    return c;
}
/* The folder of the program that [c] starts with. */
static u16 *folder(const u16 *c) {
    static u16 dir[2048]; u32 n = 0, last = 0; u16 stop = ' ';
    if (*c == '"') { c++; stop = '"'; }
    for (; *c && *c != stop && n < 2047; c++, n++) { dir[n] = *c; if (*c == '\\') last = n; }
    dir[last] = 0;
    return dir;
}

API H CreateToolhelp32Snapshot(u32,u32); API int Process32First(H,void*); API int Process32Next(H,void*);

/* Whether a program of this file name runs, whatever the case. */
static int running(const u16 *cmd, const char *name) {
    static struct { u32 size, rest[10]; char file[260]; u32 pad; } p;
    char own[260];
    if (cmd) { /* the game's own: the file name of the program [cmd] starts with */
        u32 i = 0, from = 0, n = 0; u16 stop = ' ';
        if (*cmd == '"') { cmd++; stop = '"'; }
        for (; cmd[i] && cmd[i] != stop; i++) if (cmd[i] == '\\') from = i + 1;
        for (u32 j = from; j < i && n < 259; j++) own[n++] = (char)cmd[j];
        own[n] = 0; name = own;
    }
    H all = CreateToolhelp32Snapshot(2, 0); int found = 0; p.size = 44 + 260;
    if (all == (H)-1) return 0;
    for (int more = Process32First(all, &p); more && !found; more = Process32Next(all, &p)) {
        u32 i = 0; while (name[i] && (name[i] | 32) == (p.file[i] | 32)) i++;
        found = !name[i] && !p.file[i];
    }
    CloseHandle(all); return found;
}

/* A store's launcher that a game hands itself to leaves the game's group of processes. */
static int launcher(void) { return running(0, "UbisoftGameLauncher.exe") || running(0, "upc.exe") || running(0, "Uplay.exe") || running(0, "UbisoftConnect.exe"); }

/* What Steam would install before the game's first start, as the game's install script says. */
static void install(void) {
    static u16 command[2048]; static u64 si[13];
    for (;;) {
        char *there = line(), *run = line(); H done[4] = {0}; u32 code = 0;
        if (!*there || !*run) return;
        if (GetFileAttributesA(there) != 0xffffffffu) continue;
        *(u32*)si = 104;
        if (!MultiByteToWideChar(65001, 0, run, -1, command, 2048) || !CreateProcessW(0, command, 0, 0, 0, 0, 0, folder(command), si, done)) { num("not installed ", GetLastError()); continue; }
        say("installing\n");
        WaitForSingleObject(done[0], 0xffffffffu); GetExitCodeProcess(done[0], &code); num("installer ended ", code);
        CloseHandle(done[0]); CloseHandle(done[1]);
        /* The game may quit at once, and the session end with it: what the installer registered is written now. */
        RegFlushKey((H)0xffffffff80000002ull); RegFlushKey((H)0xffffffff80000001ull);
    }
}

void start(void) {
    u32 n = 0;
    H cfg = CreateFileA("helper.cfg", 0x80000000u, 1, 0, 3, 0, 0);
    out = CreateFileA("helper.log", 0x40000000u, 3, 0, 2, 0, 0);
    if (cfg == (H)-1) end("no settings\n", 2);
    ReadFile(cfg, text, sizeof text - 1, &n, 0); CloseHandle(cfg); DeleteFileA("helper.cfg");
    char *dir = line(), *account = line(), *token = line(); u64 id = parse(line()); char *app = line();
    /* the core's own table: connect, user, utils, run callbacks */
    u32 eConnect = parse(line()), eUser = parse(line()), eUtils = parse(line()), eRun = parse(line());
    /* the user's: log on, logged on, state, token, owns, ask for a ticket, its length; and the utils': whose pipe */
    u32 uLogOn = parse(line()), uLogged = parse(line()), uState = parse(line()), uToken = parse(line()), uOwns = parse(line()), uAsk = parse(line()), uTicket = parse(line()), tApp = parse(line());
    u16 *cmd = rest();
    if (!*cmd || !tApp) end("no settings\n", 2);
    install();

    H key; u32 how;
    if (!RegCreateKeyExA((H)0xffffffff80000001ull, "Software\\Valve\\Steam\\ActiveProcess", 0, 0, 0, 0xf003f, 0, &key, &how)) {
        regn(key, "pid", GetCurrentProcessId()); regn(key, "ActiveUser", (u32)id); reg(key, "Universe", "Public");
        reg(key, "SteamClientDll", in(dir, "\\steamclient.dll")); reg(key, "SteamClientDll64", in(dir, "\\steamclient64.dll")); RegCloseKey(key);
    }
    if (!RegCreateKeyExA((H)0xffffffff80000001ull, "Software\\Valve\\Steam", 0, 0, 0, 0xf003f, 0, &key, &how)) {
        reg(key, "SteamPath", dir); reg(key, "SteamExe", in(dir, "\\steam.exe")); RegCloseKey(key);
    }
    /* Ubisoft's launcher takes Steam to be where this says, and installs it when nothing is there. */
    static const char *const machine[] = {"Software\\Valve\\Steam", "Software\\Wow6432Node\\Valve\\Steam"};
    for (int i = 0; i < 2; i++)
        if (!RegCreateKeyExA((H)0xffffffff80000002ull, machine[i], 0, 0, 0, 0xf003f, 0, &key, &how)) { reg(key, "InstallPath", dir); RegCloseKey(key); }
    SetEnvironmentVariableA("SteamPath", dir); SetDllDirectoryA(dir);
    H lib = LoadLibraryExA(in(dir, "\\steamclient64.dll"), 0, 8);
    if (!lib) { num("core not loaded ", GetLastError()); ExitProcess(3); }
    void *(*make)(const char*, int*) = GetProcAddress(lib, "CreateInterface");
    int rc = 0; void *engine = make ? make("CLIENTENGINE_INTERFACE_VERSION005", &rc) : 0;
    if (!engine) end("core not usable\n", 4);
    int pipe = 0, user = CALL(engine, eConnect, int (*)(void*, int*))(engine, &pipe);
    void *me = user ? CALL(engine, eUser, void *(*)(void*, int, int))(engine, user, pipe) : 0;
    if (!me) end("core not usable\n", 5);
    /* This pipe speaks for Steam itself. */
    void *utils = CALL(engine, eUtils, void *(*)(void*, int))(engine, pipe);
    if (utils) CALL(utils, tApp, u32 (*)(void*, u32, int))(utils, 7, 0);
    CALL(me, uToken, u64 (*)(void*, const char*, const char*))(me, token, account);
    memset(token, 0, len(token));
    CALL(me, uLogOn, void (*)(void*, u64, int))(me, id, 1);
    say("signing in\n");

    u32 appid = (u32)parse(app), last = 99, logged = 0, owned = 0, had = 0, again = 0, gone = 0; H game[4] = {0}, job = 0;
    for (u32 t = 1;; t++) {
        CALL(engine, eRun, void (*)(void*))(engine);
        u32 st = CALL(me, uState, u32 (*)(void*))(me); if (st != last) { num("state ", st); last = st; }
        if (!game[0] && CALL(me, uLogged, u8 (*)(void*))(me)) {
            if (!logged) { logged = t; say("signed in\n"); }
            if (!owned && CALL(me, uOwns, u8 (*)(void*, u32))(me, appid)) { owned = t; CALL(me, uAsk, u8 (*)(void*, u32, int))(me, appid, 0); }
            /* The list of what is owned comes a moment after signing in. */
            if (!owned && t > logged + SECONDS(20)) end("not owned\n", 9);
            u32 ticket = owned ? CALL(me, uTicket, u32 (*)(void*, u32))(me, appid) : 0; if (ticket != had) { num("ticket length ", ticket); had = ticket; }
            if (owned && t > owned + (ticket ? SECONDS(2) : SECONDS(20))) {
                SetEnvironmentVariableA("SteamAppId", app); SetEnvironmentVariableA("SteamGameId", app); SetEnvironmentVariableA("SteamOverlayGameId", app);
                SetEnvironmentVariableA("SteamClientLaunch", "1"); SetEnvironmentVariableA("SteamEnv", "1"); SetDllDirectoryA(0);
                static u64 si[13]; *(u32*)si = 104;
                if (!CreateProcessW(0, cmd, 0, 0, 0, 4 /* suspended */, 0, folder(cmd), si, game)) { num("game not started ", GetLastError()); ExitProcess(7); }
                job = CreateJobObjectW(0, 0);
                /* A store's launcher asks to leave the group, and is refused its start unless that is allowed. */
                static u32 limits[36]; limits[4] = 0x800; if (job) SetInformationJobObject(job, 9, limits, sizeof limits);
                if (job && !AssignProcessToJobObject(job, game[0])) { CloseHandle(job); job = 0; }
                ResumeThread(game[1]);
                say("game started\n");
            }
        }
        if (!game[0] && !logged && t > SECONDS(60)) end("no answer\n", 8);
        if (game[0] && !WaitForSingleObject(game[0], 0)) {
            /* What it started may be the game itself: the core stays until all of them are gone. */
            u32 left[12] = {0}, code = 0;
            if (job && QueryInformationJobObject(job, 1, left, 48, 0) && left[10]) { Sleep(STEP); continue; }
            /* The launcher starts the game again; once that one is gone too, or the launcher is, so is the session. */
            int here = running(cmd, 0), with = launcher();
            if (here) again = 1;
            if (here || (with && !again)) gone = 0; else gone++;
            if ((with || again) && gone < SECONDS(10)) { Sleep(STEP); continue; }
            GetExitCodeProcess(game[0], &code); num("game ended ", code); ExitProcess(0);
        }
        Sleep(STEP);
    }
}
