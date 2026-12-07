using System;
using System.Collections;
using System.Collections.Generic;

namespace Terraria.ID;

public sealed class ContentTable<T> where T : class
{
    readonly Dictionary<int, T> values = new();

    readonly Action? onWrite;

    internal ContentTable(Action? onWrite = null)
    {
        this.onWrite = onWrite;
    }

    public T? this[int type]
    {
        get => values.TryGetValue(type, out T? value) ? value : null;
        set
        {
            onWrite?.Invoke();
            if (value == null)
                values.Remove(type);
            else
                values[type] = value;
        }
    }

    internal void Seed(int type, T value) => values[type] = value;
}

public sealed class ContentBoolTable : IEnumerable<int>
{
    readonly HashSet<int> values = new();

    public bool this[int type]
    {
        get => values.Contains(type);
        set
        {
            if (value)
                values.Add(type);
            else
                values.Remove(type);
        }
    }

    public void Add(int type) => values.Add(type);

    public IEnumerator<int> GetEnumerator() => values.GetEnumerator();

    IEnumerator IEnumerable.GetEnumerator() => values.GetEnumerator();
}

public sealed class ContentIntTable
{
    readonly Dictionary<int, int> values = new();

    readonly int fallback;

    readonly Action? onWrite;

    internal ContentIntTable(int fallback, Action? onWrite = null)
    {
        this.fallback = fallback;
        this.onWrite = onWrite;
    }

    public int this[int type]
    {
        get => values.TryGetValue(type, out int value) ? value : fallback;
        set
        {
            onWrite?.Invoke();
            values[type] = value;
        }
    }

    internal void Seed(int type, int value) => values[type] = value;

    internal IEnumerable<KeyValuePair<int, int>> All => values;
}
