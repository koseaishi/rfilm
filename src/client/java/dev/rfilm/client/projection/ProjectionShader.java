package dev.rfilm.client.projection;

import org.intellij.lang.annotations.Language;

/// The projection raycast as a GLSL compute shader, shared by the OpenGL and Vulkan paths. It mirrors
/// [CpuRaycaster] line by line; one invocation handles one face.
///
/// Bindings (std430 storage buffers): 0 occupancy bits, 1 packed faces, 2 parameters {tanX, tanY, faceCount},
/// 3 masks (out), 4 corner UVs (out).
final class ProjectionShader {
    static final int LOCAL_SIZE = 64;
    static final int BINDINGS = 5;

    private ProjectionShader() {
    }

    static String source(String version) {
        return "#version " + version + "\n" + BODY
            .replace("$LOCAL_SIZE", Integer.toString(LOCAL_SIZE))
            .replace("$RANGE", Integer.toString(ProjectionMath.RANGE))
            .replace("$SIZE_A", Integer.toString(ProjectionMath.SIZE_A))
            .replace("$SIZE_B", Integer.toString(ProjectionMath.SIZE_B))
            .replace("$SIZE_K", Integer.toString(ProjectionMath.SIZE_K))
            .replace("$SUBDIVISIONS", Integer.toString(ProjectionMath.SUBDIVISIONS))
            .replace("$MIN_DEPTH", Float.toString(ProjectionMath.MIN_DEPTH))
            .replace("$APEX_Z", Float.toString(ProjectionMath.APEX_Z));
    }

    @Language("GLSL")
    private static final String BODY = """
        layout(local_size_x = $LOCAL_SIZE) in;

        layout(std430, binding = 0) readonly buffer Occupancy { uint occupancy[]; };
        layout(std430, binding = 1) readonly buffer Faces { uint faces[]; };
        layout(std430, binding = 2) readonly buffer Params { float tanX; float tanY; uint faceCount; uint padding; };
        layout(std430, binding = 3) writeonly buffer Masks { uint masks[]; };
        layout(std430, binding = 4) writeonly buffer Uvs { vec2 uvs[]; };

        const int RANGE = $RANGE;
        const int SIZE_A = $SIZE_A;
        const int SIZE_B = $SIZE_B;
        const int SIZE_K = $SIZE_K;
        const int SUBDIVISIONS = $SUBDIVISIONS;
        const int GRID_POINTS = SUBDIVISIONS + 1;
        const int UV_PER_FACE = GRID_POINTS * GRID_POINTS;
        const float MIN_DEPTH = $MIN_DEPTH;
        const float APEX_Z = $APEX_Z;
        const float SURFACE_OFFSET = 0.001;
        const int MAX_STEPS = 96;

        const ivec3 NORMALS[6] = ivec3[6](ivec3(1, 0, 0), ivec3(-1, 0, 0), ivec3(0, 1, 0), ivec3(0, -1, 0), ivec3(0, 0, 1), ivec3(0, 0, -1));
        const ivec3 TANGENT_1[6] = ivec3[6](ivec3(0, 0, 1), ivec3(0, 0, 1), ivec3(1, 0, 0), ivec3(1, 0, 0), ivec3(1, 0, 0), ivec3(1, 0, 0));
        const ivec3 TANGENT_2[6] = ivec3[6](ivec3(0, 1, 0), ivec3(0, 1, 0), ivec3(0, 0, 1), ivec3(0, 0, 1), ivec3(0, 1, 0), ivec3(0, 1, 0));

        bool occupied(ivec3 c) {
            if (c.x < -RANGE || c.x > RANGE || c.y < -RANGE || c.y > RANGE || c.z < 0 || c.z >= SIZE_K) {
                return false;
            }
            uint i = uint((c.z * SIZE_B + (c.y + RANGE)) * SIZE_A + (c.x + RANGE));
            return (occupancy[i >> 5u] & (1u << (i & 31u))) != 0u;
        }

        float projectU(float x, float z) { return 0.5 + x / (2.0 * (z - APEX_Z) * tanX); }
        float projectV(float y, float z) { return 0.5 - y / (2.0 * (z - APEX_Z) * tanY); }

        bool visible(vec3 target) {
            ivec3 cell = ivec3(0);
            ivec3 last = ivec3(floor(target + 0.5));
            vec3 dir = target - vec3(0.0, 0.0, APEX_Z);
            ivec3 stepDir = ivec3(sign(dir));
            vec3 inv = vec3(dir.x != 0.0 ? 1.0 / abs(dir.x) : 1.0e30,
                    dir.y != 0.0 ? 1.0 / abs(dir.y) : 1.0e30,
                    dir.z != 0.0 ? 1.0 / abs(dir.z) : 1.0e30);
            vec3 tMax = vec3(0.5, 0.5, 1.0) * inv;
            for (int step = 0; step < MAX_STEPS; step++) {
                if (cell == last) {
                    return true;
                }
                float entered;
                if (tMax.x < tMax.y && tMax.x < tMax.z) {
                    entered = tMax.x;
                    cell.x += stepDir.x;
                    tMax.x += inv.x;
                } else if (tMax.y < tMax.z) {
                    entered = tMax.y;
                    cell.y += stepDir.y;
                    tMax.y += inv.y;
                } else {
                    entered = tMax.z;
                    cell.z += stepDir.z;
                    tMax.z += inv.z;
                }
                if (entered > 1.0) {
                    return true;
                }
                if (cell != last && occupied(cell)) {
                    return false;
                }
            }
            return true;
        }

        void main() {
            uint f = gl_GlobalInvocationID.x;
            if (f >= faceCount) {
                return;
            }
            uint face = faces[f];
            ivec3 cellPos = ivec3(int(face & 31u) - RANGE, int((face >> 5u) & 31u) - RANGE, int((face >> 10u) & 15u));
            uint d = (face >> 14u) & 7u;
            vec3 n = vec3(NORMALS[d]);
            vec3 t1 = vec3(TANGENT_1[d]);
            vec3 t2 = vec3(TANGENT_2[d]);
            vec3 corner = vec3(cellPos) + n * 0.5 - t1 * 0.5 - t2 * 0.5;

            vec2 grid[UV_PER_FACE];
            bool front[UV_PER_FACE];
            for (int j = 0; j < GRID_POINTS; j++) {
                for (int i = 0; i < GRID_POINTS; i++) {
                    vec3 q = corner + t1 * (float(i) / float(SUBDIVISIONS)) + t2 * (float(j) / float(SUBDIVISIONS));
                    int g = j * GRID_POINTS + i;
                    front[g] = q.z > 0.0;
                    grid[g] = front[g] ? vec2(projectU(q.x, q.z), projectV(q.y, q.z)) : vec2(-1.0);
                    uvs[f * uint(UV_PER_FACE) + uint(g)] = grid[g];
                }
            }

            uint mask = 0u;
            for (int j = 0; j < SUBDIVISIONS; j++) {
                for (int i = 0; i < SUBDIVISIONS; i++) {
                    vec3 p = corner + t1 * ((float(i) + 0.5) / float(SUBDIVISIONS)) + t2 * ((float(j) + 0.5) / float(SUBDIVISIONS)) + n * SURFACE_OFFSET;
                    if (p.z <= MIN_DEPTH) {
                        continue;
                    }
                    vec2 lo = vec2(1.0e30);
                    vec2 hi = vec2(-1.0e30);
                    bool inFront = true;
                    for (int c = 0; c < 4; c++) {
                        int g = (j + (c >> 1)) * GRID_POINTS + (i + (c & 1));
                        inFront = inFront && front[g];
                        lo = min(lo, grid[g]);
                        hi = max(hi, grid[g]);
                    }
                    if (!inFront || hi.x < 0.0 || lo.x > 1.0 || hi.y < 0.0 || lo.y > 1.0) {
                        continue;
                    }
                    if (visible(p)) {
                        mask |= 1u << uint(j * SUBDIVISIONS + i);
                    }
                }
            }
            masks[f] = mask;
        }
        """;
}
