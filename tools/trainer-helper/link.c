/* Runs Wand's service in the game that starter.exe loaded this into. Part of PortKraken, GPL-3.0; the service is Wand's.
 *
 * link.cfg beside this file has a line each for: the service's file, beside this one as well, and what it is started
 * with. link.txt is written for WandSession.kt: the game's number and this folder, as Windows has them. What happened
 * goes to link.log. */
#include "win.h"
static u16 dir[1024]; static u32 dirs;
static u16 *in(const char *name) { static u16 p[2][1024]; static int turn; u16 *d = p[turn ^= 1]; u32 n = 0; for (; n < dirs; n++) d[n] = dir[n]; while (*name && n < 1023) d[n++] = (u8)*name++; d[n] = 0; return d; }

/* The service looks at who signed its files by the certificate's SHA-256 (property 107), which Wine 11 can't tell. */
typedef struct { u32 kind; u8 *bytes; u32 size; H info, store; } Certificate;
static int (*asked)(Certificate*, u32, H, u32*); static int (*hash)(H, u32, u32, const u8*, u32, u8*, u32*);
static int property(Certificate *c, u32 id, H to, u32 *size) {
    if (id != 107) return asked(c, id, to, size);
    if (!to) { *size = 32; return 1; }
    if (*size < 32) { *size = 32; SetLastError(234); return 0; }
    *size = 32;
    return hash(0, 0x800c, 0, c->bytes, c->size, to, size);
}
static int same(const char *a, const char *b) { while (*a && *a == *b) a++, b++; return *a == *b; }
static void certificates(void) {
    static const char name[] = "CertGetCertificateContextProperty";
    u8 *m = LoadLibraryA("crypt32.dll"), *step = 0, *pe; u32 *exports, *names, *calls, old; u16 *order; u64 near;
    if (!m) { say("no certificates\n"); return; }
    asked = GetProcAddress(m, name); hash = GetProcAddress(m, "CryptHashCertificate");
    if (!asked || !hash) { say("no certificates\n"); return; }
    pe = m + *(u32*)(m + 0x3c); exports = (u32*)(m + *(u32*)(pe + 24 + 112));
    calls = (u32*)(m + exports[7]); names = (u32*)(m + exports[8]); order = (u16*)(m + exports[9]);
    /* An export is told by its distance, so what stands in for it has to be near. */
    for (near = ((u64)m + *(u32*)(pe + 24 + 56) + 0xffff) & ~0xffffull; !step && near < (u64)m + 0x7fff0000ull; near += 0x10000) step = VirtualAlloc((H)near, 4096, 0x3000, 4);
    if (!step) { say("no room for certificates\n"); return; }
    step[0] = 0x48; step[1] = 0xb8; *(u64*)(step + 2) = (u64)property; step[10] = 0xff; step[11] = 0xe0; /* mov rax, property; jmp rax */
    VirtualProtect(step, 4096, 0x20, &old);
    for (u32 i = 0; i < exports[6]; i++) if (same((char*)m + names[i], name)) {
        u32 *e = &calls[order[i]]; VirtualProtect(e, 4, 4, &old); *e = (u32)(step - m); VirtualProtect(e, 4, old, &old);
        return;
    }
}
static u32 run(H unused) {
    u32 n = 0, code = 0; H f, service, thread; u32 (*start)(char*); char *file, *with, *own; static char told[4096]; (void)unused;
    out = CreateFileW(in("link.log"), 0x40000000u, 3, 0, 2, 0, 0);
    f = CreateFileW(in("link.cfg"), 0x80000000u, 1, 0, 3, 0, 0);
    if (f == NOFILE) { say("no settings\n"); return 1; }
    ReadFile(f, text, sizeof text - 1, &n, 0); CloseHandle(f);
    file = line(); with = line();
    /* Whole before it has its name. */
    f = CreateFileW(in("link.new"), 0x40000000u, 0, 0, 2, 0, 0);
    if (f == NOFILE) { num("folder can't be written ", GetLastError()); return 1; }
    { H log = out; out = f; num("", GetCurrentProcessId()); told[WideCharToMultiByte(UTF8, 0, dir, dirs, told, sizeof told - 1, 0, 0)] = 0; say(told); say("\n"); out = log; }
    CloseHandle(f); MoveFileExW(in("link.new"), in("link.txt"), 1);
    certificates();
    service = LoadLibraryW(in(file));
    if (!service) { num("service not loaded ", GetLastError()); return 2; }
    start = GetProcAddress(service, "StartTophatServiceThread");
    if (!start) { say("another service\n"); return 3; }
    /* It keeps what it is given, so that has memory of its own. */
    own = VirtualAlloc(0, 16384, 0x3000, 4); for (n = 0; with[n]; n++) own[n] = with[n];
    say("service started\n");
    thread = CreateThread(0, 0, start, own, 0, 0);
    if (!thread) { num("service not started ", GetLastError()); return 4; }
    WaitForSingleObject(thread, 0xffffffffu); GetExitCodeThread(thread, &code);
    if ((int)code < 0) num("service refused ", (u32)-(int)code); else say("service ended\n");
    return 0;
}
int __stdcall DllMain(H self, u32 why, H reserved) {
    (void)reserved;
    if (why == 1) {
        u32 n = GetModuleFileNameW(self, dir, 1000);
        while (n && dir[n - 1] != '\\') n--;
        dirs = n; CloseHandle(CreateThread(0, 0, run, 0, 0, 0));
    }
    return 1;
}
