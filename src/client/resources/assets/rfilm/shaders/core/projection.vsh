#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:sample_lightmap.glsl>
#include <rfilm:projector.glsl>

// Position is in the beam's space (see ProjectionMath); ModelOffset is the projector's center relative to the camera.
layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in ivec2 UV2;

uniform sampler2D Sampler2;

layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
layout(location = 2) out vec4 vertexColor;
layout(location = 3) out vec3 beamPosition;
layout(location = 4) out float brightness;

void main() {
    vec3 cameraRelative = ModelOffset + beam_to_world() * Position;
    gl_Position = ProjMat * ModelViewMat * vec4(cameraRelative, 1.0);

    sphericalVertexDistance = fog_spherical_distance(cameraRelative);
    cylindricalVertexDistance = fog_cylindrical_distance(cameraRelative);
    vertexColor = Color;
    beamPosition = Position;
    vec3 light = sample_lightmap(Sampler2, UV2).rgb;
    brightness = max(light.r, max(light.g, light.b));
}
