#version 450

#include <common.glsl>
#include <app2vertex.glsl>

layout(location = 0) out vec2 panoramaUv;

void main() {
  App2VertexUnpacked vertex = getApp2VertexUnpacked();
  panoramaUv = vertex.uv;
  vec4 worldPosition = g_PrimitiveUniform.worldFromObject * vec4(vertex.position, 1.0);
  gl_Position = getClipFromWorld() * worldPosition;
  postprocessPosition(gl_Position);
}
