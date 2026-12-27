local ffi = require("ffi")
local lib = ffi.load(fixture_path or "fixture")
ffi.cdef[[
    typedef struct { float x, y; } Point;
    struct Report { char code; Point origin; double weight; int counts[3]; };
    Point initial(void);
    Point add(Point, Point);
    struct Report calculate(Point a, int n, Point b, float scale, double w,
                            Point c, const char *label, int64_t delta, struct Report old);
    void move_point(Point *p, float dx);
    Point *identity(Point *);
    double total(int n, ...);
    int struct_size(void);
    Point sum_points(int n, ...);
]]
assert(ffi.sizeof("Report") == lib.struct_size())
local a = lib.initial()
local b = lib.add(a, a)
assert(a.x == 2 and b.x == 4 and b.y == 6)
local old = ffi.new("Report")
old.counts[2] = 4
local result = lib.calculate(a, 7, b, 2, 3, a, "X", 9, old)
assert(result.code == 88 and result.weight == 13)
assert(result.origin.x == 8 and result.origin.y == 12)
assert(result.counts[2] == 13 and old.counts[2] == 4)
local points = ffi.new("Point", 2)
points[1] = result.origin
lib.move_point(points[1], 0.5)
assert(points[1].x == 8.5 and result.origin.x == 8)
assert(ffi.cast("Point", lib.identity(a)).y == 3)
assert(lib.identity(nil) == nil)
assert(lib.total(0) == 0)
assert(lib.total(5, 0.5, 1.5, 2.5, 3.5, 4.5) == 12.5)
local sum = lib.sum_points(6, a, b, a, b, a, b)
assert(sum.x == 18 and sum.y == 27)
assert(ffi.sizeof("struct Report") == ffi.sizeof(result))
ffi.cdef(nil, {name = "Triple", layout = {{"x","int"}, {"y","int"}, {"z","int"}}})
assert(ffi.sizeof("Triple") == 12 and ffi.typeof("Triple").alignment == 4)
assert(not pcall(lib.add, a))
assert(not pcall(lib.add, a, a, a))
assert(not pcall(lib.add, a, old))
assert(not pcall(ffi.cdef, "void invalid(Missing value);"))
print("FFI checks passed")
