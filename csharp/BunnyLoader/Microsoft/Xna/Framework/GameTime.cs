using System;

namespace Microsoft.Xna.Framework;

public readonly partial struct GameTime
{
    public GameTime() : this(New().Pointer) { }

    public GameTime(TimeSpan totalGameTime, TimeSpan elapsedGameTime)
        : this(New(totalGameTime, elapsedGameTime, totalGameTime, elapsedGameTime).Pointer) { }

    public GameTime(TimeSpan totalRealTime, TimeSpan elapsedRealTime, bool isRunningSlowly)
        : this(New(totalRealTime, elapsedRealTime, totalRealTime, elapsedRealTime, isRunningSlowly).Pointer) { }
}
