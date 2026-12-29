using System.Collections.Immutable;
using System.Reflection.Metadata;
using System.Text;

namespace AbiCheck;

sealed class SignatureFormatter : ISignatureTypeProvider<string, object?>
{
    static readonly Dictionary<PrimitiveTypeCode, string> Primitives = Enum.GetValues<PrimitiveTypeCode>().ToDictionary(code => code, code => "System." + code);

    readonly Dictionary<EntityHandle, string> names = [];

    public string GetPrimitiveType(PrimitiveTypeCode typeCode) => Primitives[typeCode];

    public string GetTypeFromDefinition(MetadataReader reader, TypeDefinitionHandle handle, byte rawTypeKind) => Cached(handle, () => TypeNames.Of(reader, handle));

    public string GetTypeFromReference(MetadataReader reader, TypeReferenceHandle handle, byte rawTypeKind) => Cached(handle, () => TypeNames.Of(reader, handle));

    public string GetTypeFromSpecification(MetadataReader reader, object? genericContext, TypeSpecificationHandle handle, byte rawTypeKind)
    {
        return Cached(handle, () => reader.GetTypeSpecification(handle).DecodeSignature(this, genericContext));
    }

    public string GetSZArrayType(string elementType) => elementType + "[]";

    public string GetArrayType(string elementType, ArrayShape shape)
    {
        var dimensions = new string[shape.Rank];

        for (int i = 0; i < shape.Rank; i++)
        {
            int? lower = i < shape.LowerBounds.Length ? shape.LowerBounds[i] : null;
            int? size = i < shape.Sizes.Length ? shape.Sizes[i] : null;

            dimensions[i] = (lower, size) switch
            {
                (null or 0, null) => "",
                (null or 0, int count) => count.ToString(),
                (int from, null) => $"{from}...",
                (int from, int count) => $"{from}...{from + count - 1}",
            };
        }

        return elementType + "[" + string.Join(",", dimensions) + "]";
    }

    public string GetByReferenceType(string elementType) => elementType + "&";

    public string GetPointerType(string elementType) => elementType + "*";

    public string GetPinnedType(string elementType) => elementType + " pinned";

    public string GetGenericInstantiation(string genericType, ImmutableArray<string> typeArguments) => genericType + "<" + string.Join(",", typeArguments) + ">";

    public string GetGenericTypeParameter(object? genericContext, int index) => "!" + index;

    public string GetGenericMethodParameter(object? genericContext, int index) => "!!" + index;

    public string GetModifiedType(string modifier, string unmodifiedType, bool isRequired) => unmodifiedType + (isRequired ? " modreq(" : " modopt(") + modifier + ")";

    public string GetFunctionPointerType(MethodSignature<string> signature) => "method " + Header(signature.Header) + signature.ReturnType + " *" + Parameters(signature);

    public static string Header(SignatureHeader header)
    {
        var text = new StringBuilder();

        if (!header.IsInstance) text.Append("static ");
        else if (header.HasExplicitThis) text.Append("explicit ");

        if (header.CallingConvention != SignatureCallingConvention.Default) text.Append(header.CallingConvention.ToString().ToLowerInvariant()).Append(' ');

        return text.ToString();
    }

    public static string Parameters(MethodSignature<string> signature)
    {
        var text = new StringBuilder();

        if (signature.GenericParameterCount > 0) text.Append('`').Append(signature.GenericParameterCount);

        text.Append('(');

        for (int i = 0; i < signature.ParameterTypes.Length; i++)
        {
            if (i > 0) text.Append(", ");
            if (i == signature.RequiredParameterCount) text.Append("..., ");
            text.Append(signature.ParameterTypes[i]);
        }

        if (signature.Header.CallingConvention == SignatureCallingConvention.VarArgs && signature.RequiredParameterCount == signature.ParameterTypes.Length)
        {
            text.Append(signature.ParameterTypes.Length > 0 ? ", ..." : "...");
        }

        return text.Append(')').ToString();
    }

    string Cached(EntityHandle handle, Func<string> build)
    {
        if (!names.TryGetValue(handle, out string? name))
        {
            name = build();
            names[handle] = name;
        }

        return name;
    }
}
