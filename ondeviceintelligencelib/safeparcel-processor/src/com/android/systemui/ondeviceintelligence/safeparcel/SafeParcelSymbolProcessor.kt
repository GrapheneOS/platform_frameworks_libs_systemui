/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.systemui.ondeviceintelligence.safeparcel

import com.google.devtools.ksp.processing.Resolver
import com.google.devtools.ksp.processing.SymbolProcessor
import com.google.devtools.ksp.symbol.KSAnnotated
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.KSPropertyDeclaration
import com.google.devtools.ksp.symbol.KSFunctionDeclaration
import com.google.devtools.ksp.symbol.KSType
import com.google.devtools.ksp.processing.CodeGenerator
import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.processing.Dependencies
import java.io.PrintWriter

class SafeParcelSymbolProcessor(
    private val codeGenerator: CodeGenerator,
    private val logger: KSPLogger
) : SymbolProcessor {

    override fun process(resolver: Resolver): List<KSAnnotated> {
        val symbols = resolver.getSymbolsWithAnnotation("com.android.systemui.ondeviceintelligence.safeparcel.SafeParcelable.Class")

        for (symbol in symbols) {
            if (symbol is KSClassDeclaration) {
                processClass(symbol)
            }
        }
        return emptyList()
    }

    private fun processClass(classDeclaration: KSClassDeclaration) {
        val packageName = classDeclaration.packageName.asString()
        val className = classDeclaration.simpleName.asString()
        val qualifiedName = classDeclaration.qualifiedName?.asString() ?: return

        val classAnnotation = classDeclaration.annotations.find {
            it.annotationType.resolve().declaration.qualifiedName?.asString() ==
                "com.android.systemui.ondeviceintelligence.safeparcel.SafeParcelable.Class"
        } ?: return

        val creatorName = classAnnotation.arguments.find { it.name?.asString() == "creator" }?.value as? String ?: "${className}ParcelableCreator"

        logger.warn("Processing class: $qualifiedName -> $packageName.$creatorName")

        val fields = mutableMapOf<Int, ParcelableField>()

        for (property in classDeclaration.getAllProperties()) {
            val fieldAnnotation = property.annotations.find {
                it.annotationType.resolve().declaration.qualifiedName?.asString() ==
                    "com.android.systemui.ondeviceintelligence.safeparcel.SafeParcelable.Field"
            }
            if (fieldAnnotation != null) {
                val id = fieldAnnotation.arguments.find { it.name?.asString() == "id" }?.value as? Int ?: continue
                val getter = fieldAnnotation.arguments.find { it.name?.asString() == "getter" }?.value as? String

                val fieldName = property.simpleName.asString()
                val fieldType = property.type.resolve()

                fields[id] = ParcelableField(
                    property = property,
                    id = id,
                    name = fieldName,
                    readName = "_local_safe_0a1b_$fieldName",
                    type = fieldType,
                    getter = getter
                )
            }
        }

        val constructor = classDeclaration.primaryConstructor

        generateCreator(packageName, className, creatorName, fields, constructor)
    }

    private fun generateCreator(
        packageName: String,
        className: String,
        creatorName: String,
        fields: Map<Int, ParcelableField>,
        constructor: KSFunctionDeclaration?
    ) {
        val file = codeGenerator.createNewFile(
            Dependencies(false),
            packageName,
            creatorName,
            "java"
        )

        val writer = PrintWriter(file)
        writer.println("package $packageName;")
        writer.println("import android.os.Parcel;")
        writer.println("import android.os.Parcelable;")
        writer.println("import com.android.systemui.ondeviceintelligence.safeparcel.SafeParcelReader;")
        writer.println("import com.android.systemui.ondeviceintelligence.safeparcel.SafeParcelWriter;")
        writer.println("import java.util.List;")

        writer.println("public class $creatorName implements Parcelable.Creator<$className> {")

        // writeToParcel
        writer.println("    public static void writeToParcel($className obj, Parcel dest, int flags) {")
        writer.println("        int header = SafeParcelWriter.beginObjectHeader(dest);")
        for ((id, field) in fields.entries.sortedBy { it.key }) {
            val getterCall = if (field.getter != null) "obj.${field.getter}()" else "obj.get${field.name.capitalize()}()"
            val typeName = field.type.declaration.qualifiedName?.asString()
            if (typeName == "kotlin.String") {
                writer.println("        SafeParcelWriter.writeString(dest, $id, $getterCall, false);")
            } else if (typeName == "kotlin.Int") {
                writer.println("        SafeParcelWriter.writeInt(dest, $id, $getterCall);")
            } else if (typeName == "kotlin.Float") {
                writer.println("        SafeParcelWriter.writeFloat(dest, $id, $getterCall);")
            } else if (typeName == "kotlin.collections.List") {
                val typeArg = field.type.arguments.firstOrNull()?.type?.resolve()?.declaration?.qualifiedName?.asString()
                if (typeArg == "kotlin.String") {
                    writer.println("        SafeParcelWriter.writeStringList(dest, $id, $getterCall, false);")
                } else {
                    writer.println("        SafeParcelWriter.writeTypedList(dest, $id, $getterCall, false);")
                }
            }
        }
        writer.println("        SafeParcelWriter.finishObjectHeader(dest, header);")
        writer.println("    }")

        // createFromParcel
        writer.println("    public $className createFromParcel(Parcel in) {")
        writer.println("        int outerLimit = SafeParcelReader.validateObjectHeader(in);")

        for ((_, field) in fields) {
            val typeName = field.type.declaration.qualifiedName?.asString()
            if (typeName == "kotlin.String") {
                writer.println("        String ${field.readName} = null;")
            } else if (typeName == "kotlin.Int") {
                writer.println("        int ${field.readName} = 0;")
            } else if (typeName == "kotlin.Float") {
                writer.println("        float ${field.readName} = 0.0f;")
            } else if (typeName == "kotlin.collections.List") {
                 writer.println("        List ${field.readName} = null;")
            }
        }

        writer.println("        while (in.dataPosition() < outerLimit) {")
        writer.println("            int header = SafeParcelReader.readHeader(in);")
        writer.println("            switch (SafeParcelReader.getFieldId(header)) {")

        for ((id, field) in fields) {
            val typeName = field.type.declaration.qualifiedName?.asString()
            writer.println("                case $id:")
            if (typeName == "kotlin.String") {
                writer.println("                    ${field.readName} = SafeParcelReader.createString(in, header);")
            } else if (typeName == "kotlin.Int") {
                writer.println("                    ${field.readName} = SafeParcelReader.readInt(in, header);")
            } else if (typeName == "kotlin.Float") {
                writer.println("                    ${field.readName} = SafeParcelReader.readFloat(in, header);")
            } else if (typeName == "kotlin.collections.List") {
                val typeArg = field.type.arguments.firstOrNull()?.type?.resolve()?.declaration?.qualifiedName?.asString()
                if (typeArg == "kotlin.String") {
                    writer.println("                    ${field.readName} = SafeParcelReader.createStringList(in, header);")
                } else {
                     val typeArgSimple = field.type.arguments.firstOrNull()?.type?.resolve()?.declaration?.simpleName?.asString()
                    writer.println("                    ${field.readName} = SafeParcelReader.createTypedList(in, header, $typeArgSimple.CREATOR);")
                }
            }
            writer.println("                    break;")
        }

        writer.println("                default:")
        writer.println("                    SafeParcelReader.skipUnknownField(in, header);")
        writer.println("                    break;")
        writer.println("            }")
        writer.println("        }")
        writer.println("        SafeParcelReader.ensureAtEnd(in, outerLimit);")

        val params = constructor?.parameters?.map { param ->
            val paramName = param.name?.asString()
            val field = fields.values.find { it.name == paramName }
            field?.readName ?: "null"
        }?.joinToString(", ") ?: ""

        writer.println("        return new $className($params);")
        writer.println("    }")

        // newArray
        writer.println("    public ${className}[] newArray(int size) {")
        writer.println("        return new ${className}[size];")
        writer.println("    }")

        writer.println("}")
        writer.close()
    }

    private data class ParcelableField(
        val property: KSPropertyDeclaration,
        val id: Int,
        val name: String,
        val readName: String,
        val type: KSType,
        val getter: String?
    )
}
