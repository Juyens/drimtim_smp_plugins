#version 330

// Draws text. Everything is as in the game, except the letters that SMPTags uses in its menu,
// which have every moment of a drawing: this shows one at a time. They are told apart by their
// color, which also says how big the drawing is and in which moment it starts.

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:sample_lightmap.glsl>
#endif

#ifdef IS_GUI
#moj_import <minecraft:globals.glsl>
#endif

#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

in vec3 Position;
in vec4 Color;
in vec2 UV0;
#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
in ivec2 UV2;

uniform sampler2D Sampler2;
out float sphericalVertexDistance;
out float cylindricalVertexDistance;
#endif

out vec4 vertexColor;
out vec2 texCoord0;

void main() {
    vec3 position = Position;
    vertexColor = Color;
    texCoord0 = UV0;

#ifdef IS_GUI
    ivec3 mark = ivec3(round(Color.rgb * 255.0));
    if (mark.r == 3 && mark.g >= 216 && mark.g < 224) {
        int code = (mark.g - 216) * 256 + mark.b;
        int start = code % 32;
        bool detailed = code >= 1024;
        ivec2 size = ivec2((code / 32) % 32 + 1, detailed ? 32 : 16);
        ivec2 grid = detailed ? ivec2(6, 6) : ivec2(4, 8);

        int moment = (int(mod(GameTime * 24000.0 + 0.01, 64.0) / 2.0) + start) % 32;
        ivec2 cell = ivec2(moment % grid.x, moment / grid.x);
        // The game leaves a margin of a hundredth of a pixel inside each letter, so what is just before
        // a pixel is its right or bottom side. The number of the corner can't be trusted.
        ivec2 end = ivec2(step(0.5, fract(UV0 * 256.0)));

        position.xy -= vec2(end * (grid - 1) * size) * (detailed ? 0.5 : 1.0);
        texCoord0 += vec2((cell - end * (grid - 1)) * size) / 256.0;
        vertexColor = vec4(1.0, 1.0, 1.0, Color.a);
    }
#endif

    gl_Position = ProjMat * ModelViewMat * vec4(position, 1.0);

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
    sphericalVertexDistance = fog_spherical_distance(Position);
    cylindricalVertexDistance = fog_cylindrical_distance(Position);
    vertexColor = Color * sample_lightmap(Sampler2, UV2);
#endif
}
