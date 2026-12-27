package dev.rez.screenshift

import android.graphics.BlendMode
import android.graphics.BlendModeColorFilter
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntSize

// The backdrop is already aligned to the bar. Keep the controls outside this effect.
@RequiresApi(31)
internal fun glassEffect(size: IntSize, density: Float, top: Color, bottom: Color):
    androidx.compose.ui.graphics.RenderEffect {
    if (Build.VERSION.SDK_INT >= 33 && size != IntSize.Zero) {
        try {
            return refract(size, density, top, bottom).asComposeRenderEffect()
        } catch (e: IllegalArgumentException) {
            Log.w("Screenshift", "Using frosted navigation fallback", e)
        }
    }
    val tint = BlendModeColorFilter(top.copy(alpha = .78f).toArgb(), BlendMode.SRC_OVER)
    return RenderEffect.createColorFilterEffect(tint, frost(18f * density)).asComposeRenderEffect()
}

@RequiresApi(31)
private fun frost(radius: Float) =
    RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)

@RequiresApi(33)
private fun refract(size: IntSize, density: Float, top: Color, bottom: Color): RenderEffect {
    val lens = RuntimeShader(NAV_LENS).apply {
        setFloatUniform("bounds", size.width.toFloat(), size.height.toFloat())
        setColorUniform("upperTint", top.toArgb())
        setColorUniform("lowerTint", bottom.toArgb())
    }
    return RenderEffect.createChainEffect(
        RenderEffect.createRuntimeShaderEffect(lens, "backdrop"), frost(3.2f * density)
    )
}

private const val NAV_LENS = """
    uniform shader backdrop;
    uniform float2 bounds;
    layout(color) uniform half4 upperTint;
    layout(color) uniform half4 lowerTint;

    half4 main(float2 p) {
        // Nearest point on the capsule spine gives a continuous normal around both ends.
        float r = bounds.y * 0.5;
        float2 q = p - 0.5 * bounds;
        float span = max(0.0, bounds.x * 0.5 - r);
        float2 v = q - float2(clamp(q.x, -span, span), 0.0);
        float d = length(v);
        float2 n = v / max(d, 0.001);
        float t = clamp(d / r, 0.0, 1.0);
        float bevel = smoothstep(0.57, 1.0, t);
        float2 bend = n * r * (0.045 * t + 0.43 * bevel * bevel);
        float2 uv = p - bend;
        float2 fringe = n * (0.027 * r * bevel);
        half3 scene = half3(backdrop.eval(uv - fringe).r,
                            backdrop.eval(uv).g,
                            backdrop.eval(uv + fringe).b);

        // Smoked center for the labels, clearer curved glass at the perimeter.
        half3 tint = mix(upperTint.rgb, lowerTint.rgb, half(p.y / bounds.y));
        half3 glass = mix(tint, scene, half(0.23 + 0.48 * bevel));

        // Two short opposing glints, strongest where the rounded ends catch light.
        float light = dot(n, float2(-0.7071, -0.7071));
        float glint = pow(abs(light), 12.0) * (light > 0.0 ? 0.32 : 0.18);
        float edge = smoothstep(0.915, 0.995, t);
        glass += half(edge * glint) * half3(0.88, 0.94, 1.0);
        return half4(glass, 1.0);
    }
"""
