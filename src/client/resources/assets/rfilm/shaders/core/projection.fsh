#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>
#include <rfilm:projector.glsl>

uniform sampler2D Sampler0;
// The subtitle layer (see SubtitleTexture): rendered, so stored bottom-up, with premultiplied colors.
uniform sampler2D Sampler1;
// One bit per block of each tracked section (see OccluderStore), WORDS_PER_SECTION words per slot.
uniform usamplerBuffer Occluders;

layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
layout(location = 2) in vec4 vertexColor;
layout(location = 3) in vec3 beamPosition;
layout(location = 4) in float brightness;

layout(location = 0) out vec4 fragColor;

// Each step crosses one cell boundary, and a walk inside the grid crosses fewer than 3 * (RANGE + 1); this leaves headroom.
const int MAX_STEPS = 96;

bool occupied(ivec3 cell) {
    if (any(lessThan(cell, ivec3(-RANGE, -RANGE, 0))) || any(greaterThan(cell, ivec3(RANGE)))) {
        return false;
    }
    ivec3 world = ProjectorOrigin.xyz + cell.x * ProjectorRight.xyz + cell.y * ProjectorUp.xyz + cell.z * ProjectorFacing.xyz;
    ivec3 table = (world >> 4) - SectionTableOrigin.xyz;
    int entry = (table.x * TABLE_SIZE + table.y) * TABLE_SIZE + table.z;
    int slot = SectionSlots[entry >> 2][entry & 3];
    ivec3 local = world & 15;
    int bit = (local.y << 8) | (local.z << 4) | local.x;
    uint word = texelFetch(Occluders, slot * WORDS_PER_SECTION + (bit >> 5)).r;
    return ((word >> uint(bit & 31)) & 1u) != 0u;
}

// Walks the cells on the straight line from the apex to the target (Amanatides and Woo) and reports whether it reaches
// the target's cell without crossing an occupied cell. The apex is on the projector's back face, so the walk starts in
// the projector's cell with the next z boundary a whole block ahead (targets are always ahead).
bool reachedFromApex(vec3 target) {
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
    vec3 p = beamPosition;
    float depth = p.z - (APEX_Z);
    vec2 uv = vec2(0.5 + p.x / (2.0 * depth * BeamTangents.x), 0.5 - p.y / (2.0 * depth * BeamTangents.y));
    if (p.z <= MIN_DEPTH || any(lessThan(uv, vec2(0.0))) || any(greaterThan(uv, vec2(1.0))) || !reachedFromApex(p)) {
        discard;
    }
    // An explicit level: implicit derivatives are undefined after the discard above.
    vec4 picture = textureLod(Sampler0, uv, 0.0);
    vec4 subtitle = textureLod(Sampler1, vec2(uv.x, 1.0 - uv.y), 0.0);
    picture = vec4(picture.rgb * (1.0 - subtitle.a) + subtitle.rgb, picture.a + subtitle.a * (1.0 - picture.a));
    vec4 color = vec4(picture.rgb, picture.a * mix(DARK_ALPHA, BRIGHT_ALPHA, brightness)) * vertexColor * ColorModulator;
    fragColor = apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd,
        FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
}
