package dev.rez.screenshift

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.unit.IntSize

// Only the small bar's backdrop gets filtered. The text and icons stay in a sharp layer.
@RequiresApi(31)
internal fun glassEffect(size: IntSize, density: Float): androidx.compose.ui.graphics.RenderEffect {
    val blur = RenderEffect.createBlurEffect(9f * density, 9f * density, Shader.TileMode.CLAMP)
    if (Build.VERSION.SDK_INT < 33) return blur.asComposeRenderEffect()
    return runCatching { lens(size, blur) }.getOrDefault(blur).asComposeRenderEffect()
}

@RequiresApi(33)
private fun lens(size: IntSize, blur: RenderEffect): RenderEffect {
    val shader = RuntimeShader("""
        uniform shader backdrop;
        uniform float2 bounds;
        half4 main(float2 p) {
            float2 q = p - bounds * 0.5;
            float r = bounds.y * 0.5;
            float span = max(0.0, bounds.x * 0.5 - r);
            float2 v = q - float2(clamp(q.x, -span, span), 0.0);
            float d = length(v);
            float2 n = v / max(1.0, d);
            float rim = smoothstep(0.54, 1.0, d / r);
            float2 sampleAt = p - n * (r * 0.33 * rim);
            half4 pixel = backdrop.eval(sampleAt);
            float light = dot(n, float2(-0.48, -0.87));
            float shine = rim * rim * (0.12 + 0.30 * max(light, 0.0));
            return half4(mix(pixel.rgb, half3(1.0), half(shine)), 1.0);
        }
    """)
    shader.setFloatUniform("bounds", size.width.toFloat(), size.height.toFloat())
    return RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(shader, "backdrop"), blur)
}
