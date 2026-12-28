/* The little of Windows that both programs need. Part of PortKraken, GPL-3.0. */
typedef unsigned long long u64; typedef unsigned int u32; typedef unsigned short u16; typedef unsigned char u8; typedef void *H;
#define API __declspec(dllimport)
#define NOFILE ((H)-1)
API H GetModuleHandleA(const char*); API H LoadLibraryA(const char*); API H LoadLibraryW(const u16*); API H GetProcAddress(H, const char*); API u32 GetLastError(void); API void SetLastError(u32);
API H CreateFileA(const char*, u32, u32, H, u32, u32, H); API H CreateFileW(const u16*, u32, u32, H, u32, u32, H); API int ReadFile(H, void*, u32, u32*, H); API int WriteFile(H, const void*, u32, u32*, H);
API int CloseHandle(H); API int DeleteFileA(const char*); API int MoveFileExW(const u16*, const u16*, u32);
API H VirtualAlloc(H, u64, u32, u32); API int VirtualProtect(H, u64, u32, u32*); API H VirtualAllocEx(H, H, u64, u32, u32); API int WriteProcessMemory(H, H, const void*, u64, u64*);
API H CreateThread(H, u64, H, H, u32, u32*); API H CreateRemoteThread(H, H, u64, H, H, u32, u32*); API u32 WaitForSingleObject(H, u32); API int GetExitCodeThread(H, u32*); API int GetExitCodeProcess(H, u32*);
API void Sleep(u32); API void ExitProcess(u32); API u32 GetCurrentProcessId(void); API H OpenProcess(u32, int, u32); API u32 ResumeThread(H); API u16 *GetCommandLineW(void);
API int CreateProcessW(const u16*, u16*, H, H, int, u32, H, const u16*, H, H); API H CreateJobObjectW(H, const u16*); API int AssignProcessToJobObject(H, H); API int QueryInformationJobObject(H, int, void*, u32, u32*);
API u32 GetFullPathNameW(const u16*, u32, u16*, u16**); API u32 GetModuleFileNameW(H, u16*, u32);
API int MultiByteToWideChar(u32, u32, const char*, int, u16*, int); API int WideCharToMultiByte(u32, u32, const u16*, int, char*, int, const char*, int*);
#define UTF8 65001
int _fltused = 1;
void *memset(void *p, int c, u64 n) { volatile u8 *b = p; while (n--) *b++ = (u8)c; return p; }

static H out;
static u32 len(const char *s) { u32 n = 0; while (s[n]) n++; return n; }
static void say(const char *s) { u32 w; WriteFile(out, s, len(s), &w, 0); }
static void num(const char *what, u64 v) { char b[24]; int i = 23; b[i] = 0; b[--i] = '\n'; do b[--i] = '0' + v % 10; while (v /= 10); say(what); say(b + i); }
static char text[16384]; static char *at = text;
static char *line(void) { char *s = at; while (*at && *at != '\n') at++; if (*at) *at++ = 0; return s; }
