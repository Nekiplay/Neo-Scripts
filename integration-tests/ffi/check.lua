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

ffi.cdef[[
    Report transform(ptr fn, Point *p, Report old);
    Point combine(ptr fn);
    int run_zero(ptr fn);
    void notify(ptr fn);
    Point *forward(ptr fn, Point *p);
]]
local saved
local transform = ffi.callback([[
    struct Report(Point, int n, struct Report, float, double, Point,
                  const char *label, int64_t, Point *)
]], function(first, n, report, scale, weight, second, label, delta, ptr)
    assert(first.x == 2 and n == 7 and report.counts[2] == 4)
    assert(scale == 2.5 and weight == 4.25 and second.y == 3)
    assert(ffi.string(label) == "test" and delta == 5000000000)
    first.x = 100
    ffi.cast("Point", ptr).y = 23
    report.origin = lib.add(first, second)
    report.weight = scale * weight
    report.counts[2] = n
    saved = report
    return report
end)
local transformed = lib.transform(transform, a, old)
assert(a.x == 2 and a.y == 23 and old.counts[2] == 4)
assert(transformed.origin.x == 102 and transformed.weight == 10.625)
saved.counts[2] = 88
assert(saved.origin.y == 6 and transformed.counts[2] == 7)
local pair = lib.combine(ffi.callback("Point(Point, Point)", lib.add))
assert(pair.x == 4 and pair.y == 6)
assert(lib.run_zero(ffi.callback("int(void)", function() return 42 end)) == 42)
local received
lib.notify(ffi.callback("void(int,int,int,int,int,int)", function(...)
    received = table.concat({...}, ",")
end))
assert(received == "1,2,3,4,5,6")
local forward = ffi.callback("Point *(Point *)", function(p) return p end)
assert(ffi.cast("Point", lib.forward(forward, a)).y == 23)
assert(lib.forward(forward, nil) == nil)
assert(not pcall(ffi.callback, "int(int, ...)", function() end))
assert(not pcall(ffi.callback, "int(int)", function() end, {"double"}))
assert(not pcall(ffi.callback, "int(int, ...)", function() end, {"void"}))
assert(not pcall(ffi.callback, "int(int, ...)", function() end, {"Missing"}))
assert(not pcall(ffi.callback, "int(int, ...)", function() end, {[2]="int"}))
if fixture_arch == "amd64" or fixture_arch == "x86_64" then
    ffi.cdef[[
        Report variadic_report(ptr fn, Report old, Point *p);
        double variadic_scalar(ptr fn);
        int variadic_empty(ptr fn);
    ]]
    local cb = ffi.callback("Report(int, ...)", function(n, ...)
        assert(n == select("#", ...))
        local f, i, u, flag, point, report, text, p, null = ...
        assert(f == 1.25 and i == -7 and u == 60000 and flag == true)
        assert(ffi.string(text) == "hello" and null == nil)
        ffi.cast("Point", p).x = 40
        report.origin = point
        report.counts[2] = report.counts[2] + n
        return report
    end, {"float", "int8_t", "uint16_t", "bool", "Point", "struct Report",
          "const char *", "Point *", "ptr"})
    local r = lib.variadic_report(cb, old, a)
    assert(a.x == 40 and r.origin.y == 3 and r.counts[2] == 13 and old.counts[2] == 4)
    local sum = ffi.callback("double(int count, ...)", function(n, x, y, z)
        assert(n == 3 and z == 5000000000)
        return x + y
    end, {"float", "double", "int64_t"})
    assert(lib.variadic_scalar(sum) == 4.625)
    assert(lib.variadic_empty(ffi.callback("int(int, ...)", function(n) return n + 12 end, {})) == 12)
else
    assert(not pcall(ffi.callback, "int(int, ...)", function() end, {"double"}))
end
assert(not pcall(ffi.callback, "void(Missing)", function() end))
-- Lua errors and invalid return types cannot unwind through native code.
assert(lib.run_zero(ffi.callback("int()", function() error("expected error") end)) == 0)
local empty = lib.combine(ffi.callback("Point(Point,Point)", function() return old end))
assert(empty.x == 0 and empty.y == 0)
print("FFI checks passed")
