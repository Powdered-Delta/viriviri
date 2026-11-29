#version 450

layout(std140, set = 3, binding = 0) uniform MaterialUniform {
  vec4 skyBrightness;
} g_MaterialUniform;
layout(set = 3, binding = 1) uniform sampler2D skyPanorama;
layout(location = 0) in vec2 panoramaUv;
layout(location = 0) out vec4 outColor;

void main() {
  vec3 panorama = texture(skyPanorama, panoramaUv).rgb;
  outColor = vec4(panorama * g_MaterialUniform.skyBrightness.x, 1.0);
}
