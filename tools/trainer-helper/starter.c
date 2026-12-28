/* Starts a game and has it load link.dll once it has been up for a while. Part of PortKraken, GPL-3.0.
 *
 *   starter.exe "Z:\game\game.exe" its options
 *
 * starter.cfg in the current folder has a line each for: the name of the game's program (what is started may only start
 * it), how many seconds it is left alone first, a program that starts the game in its turn, or nothing, and a program to
 * open then in place of loading link.dll, or nothing. Both are told from this folder. What happened goes to starter.log. */
#include "win.h"
typedef struct { u32 size, usage, pid; u64 heap; u32 module, threads, parent; int priority; u32 flags; char exe[260]; } Entry;
API H CreateToolhelp32Snapshot(u32, u32); API int Process32First(H, Entry*); API int Process32Next(H, Entry*);
#define STEP 250 /* ms */
#define TRIES (10 * 60 * 1000 / STEP)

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
static int low(int c) { return c >= 'A' && c <= 'Z' ? c + 32 : c; }
static int same(const char *a, const char *b) { while (*a && low(*a) == low(*b)) a++, b++; return !*a && !*b; }
static u32 find(const char *name) {
    static Entry e; u32 pid = 0; H all = CreateToolhelp32Snapshot(2, 0);
    if (all == NOFILE) return 0;
    e.size = sizeof e;
    /* The newest of them: a launcher may start the game again under its own name. */
    for (int more = Process32First(all, &e); more; more = Process32Next(all, &e)) if (same(e.exe, name)) pid = e.pid;
    CloseHandle(all);
    return pid;
}
static void enter(u32 pid) {
    static u16 dll[1024]; u32 code = 0; H game = OpenProcess(0x43A, 0, pid), thread; u8 *there;
    if (!game) { num("game not opened ", GetLastError()); return; }
    GetFullPathNameW(L"link.dll", 1024, dll, 0);
    there = VirtualAllocEx(game, 0, sizeof dll, 0x3000, 4);
    if (!there || !WriteProcessMemory(game, there, dll, sizeof dll, 0)) { num("game not entered ", GetLastError()); CloseHandle(game); return; }
    thread = CreateRemoteThread(game, 0, 0, GetProcAddress(GetModuleHandleA("kernel32.dll"), "LoadLibraryW"), there, 0, 0);
    if (!thread) num("game not entered ", GetLastError());
    else { if (!WaitForSingleObject(thread, 60000)) GetExitCodeThread(thread, &code); say(code ? "entered\n" : "link not loaded\n"); CloseHandle(thread); }
    CloseHandle(game);
}
/* Opens the player's own trainer, in its folder. */
static void open(const char *path) {
    static u16 told[1024], full[1024], cmd[1100]; static u64 si[13], made[3]; u16 *c, *d = cmd;
    MultiByteToWideChar(UTF8, 0, path, -1, told, 1024); GetFullPathNameW(told, 1024, full, 0);
    *d++ = '"'; for (c = full; *c; ) *d++ = *c++; *d++ = '"'; *d = 0;
    *(u32*)si = 104;
    if (!CreateProcessW(full, cmd, 0, 0, 0, 0, 0, folder(cmd), si, made)) { num("trainer not started ", GetLastError()); return; }
    CloseHandle((H)made[0]); CloseHandle((H)made[1]); say("trainer started\n");
}

void start(void) {
    static u64 si[13], game[3]; static u16 cmd[16384]; u32 n = 0, wait = 0, pid = 0, up = 0, code = 0; H cfg, job; u16 *c, *d = cmd, *dir;
    out = CreateFileA("starter.log", 0x40000000u, 3, 0, 2, 0, 0);
    cfg = CreateFileA("starter.cfg", 0x80000000u, 1, 0, 3, 0, 0);
    if (cfg != NOFILE) { ReadFile(cfg, text, sizeof text - 1, &n, 0); CloseHandle(cfg); }
    char *name = line(), *seconds = line(), *first = line(), *own = line();
    while (*seconds >= '0' && *seconds <= '9') wait = wait * 10 + (u32)(*seconds++ - '0');
    if (*first) {
        static u16 told[1024], full[1024];
        MultiByteToWideChar(UTF8, 0, first, -1, told, 1024); GetFullPathNameW(told, 1024, full, 0);
        *d++ = '"'; for (c = full; *c; ) *d++ = *c++; *d++ = '"'; *d++ = ' ';
    }
    for (c = rest(); *c && d < cmd + 16383; ) *d++ = *c++;
    dir = folder(cmd);
    *(u32*)si = 104;
    if (!CreateProcessW(0, cmd, 0, 0, 0, 4 /* suspended */, 0, dir, si, game)) { num("game not started ", GetLastError()); ExitProcess(7); }
    job = CreateJobObjectW(0, 0);
    if (job && !AssignProcessToJobObject(job, (H)game[0])) { CloseHandle(job); job = 0; }
    ResumeThread((H)game[1]);
    say("game started\n");
    for (u32 t = 0;; t++) {
        if (*name && t < TRIES) {
            u32 now = find(name);
            if (now != pid) { pid = now; up = 0; }
            if (pid && ++up * STEP >= wait * 1000) { if (*own) open(own); else enter(pid); *name = 0; }
        }
        if (!WaitForSingleObject((H)game[0], STEP)) {
            /* What it started may be the game itself. */
            u32 left[12] = {0};
            if (job && QueryInformationJobObject(job, 1, left, 48, 0) && left[10]) { Sleep(STEP); continue; }
            GetExitCodeProcess((H)game[0], &code); num("game ended ", code); ExitProcess(0);
        }
    }
}
