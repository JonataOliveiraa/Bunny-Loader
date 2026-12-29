using System.Reflection.Metadata;

namespace AbiCheck;

static class TypeNames
{
    public static string Of(MetadataReader reader, TypeDefinitionHandle handle)
    {
        TypeDefinition type = reader.GetTypeDefinition(handle);
        string name = reader.GetString(type.Name);

        TypeDefinitionHandle outer = type.GetDeclaringType();
        if (!outer.IsNil) return Of(reader, outer) + "/" + name;

        return Qualify(reader.GetString(type.Namespace), name);
    }

    public static string Of(MetadataReader reader, TypeReferenceHandle handle)
    {
        TypeReference type = reader.GetTypeReference(handle);
        string name = reader.GetString(type.Name);

        if (type.ResolutionScope.Kind == HandleKind.TypeReference) return Of(reader, (TypeReferenceHandle)type.ResolutionScope) + "/" + name;

        return Qualify(reader.GetString(type.Namespace), name);
    }

    public static string Of(MetadataReader reader, ExportedTypeHandle handle)
    {
        ExportedType type = reader.GetExportedType(handle);
        string name = reader.GetString(type.Name);

        if (type.Implementation.Kind == HandleKind.ExportedType) return Of(reader, (ExportedTypeHandle)type.Implementation) + "/" + name;

        return Qualify(reader.GetString(type.Namespace), name);
    }

    public static string? AssemblyOf(MetadataReader reader, TypeReferenceHandle handle)
    {
        EntityHandle scope = reader.GetTypeReference(handle).ResolutionScope;

        while (scope.Kind == HandleKind.TypeReference) scope = reader.GetTypeReference((TypeReferenceHandle)scope).ResolutionScope;

        return scope.Kind == HandleKind.AssemblyReference ? reader.GetString(reader.GetAssemblyReference((AssemblyReferenceHandle)scope).Name) : null;
    }

    public static EntityHandle GenericDefinitionOf(MetadataReader reader, TypeSpecificationHandle handle)
    {
        BlobReader blob = reader.GetBlobReader(reader.GetTypeSpecification(handle).Signature);

        if (blob.ReadSignatureTypeCode() != SignatureTypeCode.GenericTypeInstance) return default;

        blob.ReadSignatureTypeCode();
        return blob.ReadTypeHandle();
    }

    static string Qualify(string space, string name) => space.Length == 0 ? name : space + "." + name;
}
