sampler uImage0 : register(s0);
int uCount;
bool uFlip;
float4 uRows[4];
float3 uColor;
float2 uScreenResolution;

#include "Shared/BLLoops.fxh"

float4 Gaps(float2 coords : TEXCOORD0) : COLOR0
{
    return uRows[0] * coords.x + uRows[2] * coords.y;
}

float4 Position(float2 coords : TEXCOORD0, float2 position : VPOS) : COLOR0
{
    float2 uv = position / uScreenResolution;
    float error = abs(uv.x - coords.x) + abs(uv.y - coords.y);
    return float4(uv, saturate(error * 20), 1);
}

technique Technique1
{
    pass Loops
    {
        PixelShader = compile ps_3_0 Loops();
    }
    pass Gaps
    {
        PixelShader = compile ps_3_0 Gaps();
    }
    pass Position
    {
        PixelShader = compile ps_3_0 Position();
    }
}
