#ifndef RFILM_PROJECTOR_GLSL
#define RFILM_PROJECTOR_GLSL

// Written by ProjectionRenderer.writeUniform. Positions in the beam's space map to the world along Right, Up and
// Facing; SectionSlots holds the occluder slot of each section of a TABLE_SIZE^3 table starting at SectionTableOrigin.
layout(std140) uniform Projector {
    ivec4 ProjectorOrigin;
    ivec4 ProjectorRight;
    ivec4 ProjectorUp;
    ivec4 ProjectorFacing;
    ivec4 SectionTableOrigin;
    vec4 BeamTangents;
    ivec4 SectionSlots[SLOT_VECTORS];
};

mat3 beam_to_world() {
    return mat3(vec3(ProjectorRight.xyz), vec3(ProjectorUp.xyz), vec3(ProjectorFacing.xyz));
}

#endif
