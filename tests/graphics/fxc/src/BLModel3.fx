sampler uImage0 : register(s0);
int uCount;
bool uFlip;
float4 uRows[4];
float3 uColor;
float2 uScreenResolution;

float4 Loops(float2 coords : TEXCOORD0) : COLOR0
{
    float sum = 0;
    [loop]
    for (int i = 0; i < uCount; i++)
        sum += 0.125;
    float4 color = float4(sum, 0, uColor.b, 1);
    [branch]
    if (uFlip)
    {
        [loop]
        for (int k = 0; k < uCount; k++)
            color.g += 0.25;
    }
    return color;
}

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
