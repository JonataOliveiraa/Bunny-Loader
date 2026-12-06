namespace Microsoft.Xna.Framework.Input;

public partial struct KeyboardState
{
    public KeyboardState(params Keys[] keys)
    {
        if (keys == null) return;

        foreach (Keys key in keys)
        {
            uint mask = 1u << ((int)key & 0x1f);
            switch ((int)key >> 5)
            {
                case 0: keys0 |= mask; break;
                case 1: keys1 |= mask; break;
                case 2: keys2 |= mask; break;
                case 3: keys3 |= mask; break;
                case 4: keys4 |= mask; break;
                case 5: keys5 |= mask; break;
                case 6: keys6 |= mask; break;
                case 7: keys7 |= mask; break;
            }
        }
    }

    public readonly KeyState this[Keys key]
    {
        get
        {
            uint mask = 1u << ((int)key & 0x1f);
            uint word = ((int)key >> 5) switch
            {
                0 => keys0,
                1 => keys1,
                2 => keys2,
                3 => keys3,
                4 => keys4,
                5 => keys5,
                6 => keys6,
                7 => keys7,
                _ => 0u,
            };
            return (word & mask) != 0 ? KeyState.Down : KeyState.Up;
        }
    }
}
