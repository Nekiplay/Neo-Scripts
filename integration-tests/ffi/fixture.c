// MSVC: cl /std:c17 /LD fixture.c
// Linux: cc -shared -fPIC fixture.c -o fixture.so
#include <stdarg.h>
#include <stdint.h>
#ifdef _WIN32
#define API __declspec(dllexport)
#else
#define API
#endif

typedef struct { float x, y; } Point;
typedef struct { char code; Point origin; double weight; int counts[3]; } Report;

API Point initial(void) {
    Point p = { 2, 3 };
    return p;
}

API Point add(Point a, Point b) {
    a.x += b.x;
    a.y += b.y;
    return a;
}

API Report calculate(Point a, int n, Point b, float scale, double w, Point c,
                     const char *label, int64_t delta, Report old) {
    old.code = label[0];
    old.origin = add(add(a, b), c);
    old.weight = w * scale + n;
    old.counts[2] += (int)delta;
    return old;
}

API void move_point(Point *p, float dx) { p->x += dx; }
API Point *identity(Point *p) { return p; }

API double total(int n, ...) {
    va_list args;
    va_start(args, n);
    double sum = 0;
    for (int i = 0; i < n; ++i) sum += va_arg(args, double);
    va_end(args);
    return sum;
}

API int struct_size(void) { return sizeof(Report); }

API Point sum_points(int n, ...) {
    Point p = { 0, 0 };
    va_list args;
    va_start(args, n);
    for (int i = 0; i < n; ++i) p = add(p, va_arg(args, Point));
    va_end(args);
    return p;
}

typedef Report (*Transform)(Point, int, Report, float, double, Point,
                            const char *, int64_t, Point *);

API Report transform(Transform fn, Point *p, Report old) {
    return fn(*p, 7, old, 2.5f, 4.25, initial(), "test", 5000000000LL, p);
}

API Point combine(Point (*fn)(Point, Point)) { return fn(initial(), initial()); }
API int run_zero(int (*fn)(void)) { return fn(); }
API void notify(void (*fn)(int, int, int, int, int, int)) { fn(1, 2, 3, 4, 5, 6); }
API Point *forward(Point *(*fn)(Point *), Point *p) { return fn(p); }

API Report variadic_report(Report (*fn)(int, ...), Report old, Point *p) {
    return fn(9, 1.25f, (int8_t)-7, (uint16_t)60000, (_Bool)1, initial(),
              old, "hello", p, (void *)0);
}

API double variadic_scalar(double (*fn)(int, ...)) {
    return fn(3, 0.125f, 4.5, 5000000000LL);
}

API int variadic_empty(int (*fn)(int, ...)) { return fn(0); }
