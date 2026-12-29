float4 Wave(float2 uv, float time, int steps)
{
    float a = 0;
    for (int i = 0; i < steps; i++)
    {
        if (i == 1) continue;
        a += sin(uv.x * 10 + time * i);
    }
    return float4(a, uv, 1);
}
