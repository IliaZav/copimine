"""Compile the release shaders with a standalone GL context and the pinned game includes."""
from pathlib import Path
import zipfile, re, sys

root = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(root / 'release80/gl-tools'))
import moderngl

gl = moderngl.create_standalone_context(require=410)
with zipfile.ZipFile(root / 'map74/client-api.jar') as api, zipfile.ZipFile(root / 'CopiMine-R102.jar') as z:
    def include(match):
        return api.read("assets/minecraft/shaders/include/" + match[1]).decode()
    for key in [
        "copimine/shaders/post/forge_heat",
        "copimine/shaders/post/lab_steam",
        "copimine/shaders/post/trip",
        "copimineclient/shaders/core/wave3_portal",
    ]:
        code = z.read("assets/" + key + ".fsh").decode()
        code = re.sub(r"#(?:include|moj_import) <minecraft:([a-z0-9_]+[.]glsl)>", include, code)
        outs = re.findall(r"layout\s*\(location\s*=\s*(\d+)\)\s+in\s+(\w+)\s+(\w+)\s*;", code)
        vs = "#version 330\n#extension GL_ARB_separate_shader_objects : require\n"
        vs += "".join("layout(location=" + i + ") out " + ty + " " + n + ";\n" for i, ty, n in outs)
        vs += "void main(){gl_Position=vec4(0.0);" + "".join(n + "=" + ty + "(0.0);" for _, ty, n in outs) + "}"
        program = gl.program(vertex_shader=vs, fragment_shader=code)
        if key.endswith("lab_steam"):
            assert program["CopiMineLabSteam"].size == 32
        if key.endswith("trip"):
            assert program["TripConfig"].size == 48
        print("GLSL PASS", key)
        program.release()
gl.release()
