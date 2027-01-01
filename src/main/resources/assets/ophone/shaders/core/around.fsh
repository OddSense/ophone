#version 330

#moj_import <ophone:around.glsl>
#moj_import <minecraft:dynamictransforms.glsl>

// A remembered place. What's far away, what has only just been built, and where the known world ends, is in the mist.
uniform sampler2D Sampler0;

in vec3 place;
in vec4 vertexColor;
in vec2 texCoord0;
in vec2 lightCoord;

out vec4 fragColor;

void main() {
    vec4 color = texture(Sampler0, texCoord0);
#ifdef HOLES
    if (color.a < 0.5) discard;
#endif
    float clear = (1.0 - smoothstep(Air.z, Air.w, length(place.xz))) * smoothstep(0.0, 0.85, vertexColor.a) * ColorModulator.a;
    vec3 lit = color.rgb * vertexColor.rgb * light(lightCoord);
#ifdef HOLES
    fragColor = vec4(mix(air(normalize(place)), lit, clear), 1.0);
#else
    fragColor = vec4(lit, color.a * clear);
#endif
}
