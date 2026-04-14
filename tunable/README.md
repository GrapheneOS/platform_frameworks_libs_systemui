# Tunable Framework: Architecture and Usage Guide

The Tunable framework provides a mechanism for declaring runtime-configurable,
type-safe parameters using Protocol Buffers. It is designed to facilitate rapid
prototyping, live UI tweaking (e.g., motion mechanics, spring physics,
animations) without full code recompilation for configuration changes.

--------------------------------------------------------------------------------

## 1. What it is Useful For

-   **Live UI Tweaking**: Tweak animation durations, spring physics
    (`damping_ratio`, `stiffness`), color interpolation factors, or layout
    offsets live on-device if connected to a live-editing tool or server.
-   **Rapid Prototyping**: Easily expose internal algorithm parameters to a
    debug UI container automatically generated from the proto metadata
    descriptions.
-   **Jetpack Compose Integration**: Provides native support for Compose,
    automatically exposing configurations as reactive `State<T>` streams that
    trigger recomposition when tweaked.

## 2. How to Use the Tunable Framework

### Step 1: Define Your Configuration Proto

Create a proto file (e.g., `example_config.proto`) in your component. Import the
framework schema to access metadata extensions, and import type libraries if
using reusable types like springs.

```proto
edition = "2024";
package com.android.mechanics.demo.demos;

import "tunables.proto"; // Import framework options extensions
import "springs.proto";  // Import framework reusable types

message ExampleConfig {
  option (com.android.tunable.tunable_unit) = { name: "exampleConfig" };

  float value = 1 [
    (com.android.tunable.tunable_field) = { label: "Value" description: "A test factor" },
    (com.android.tunable.tunable_number) = { min_value: 0.0 max_value: 100.0 }
  ];

  com.android.tunable.SpringParameters spring = 2 [
    (com.android.tunable.tunable_field) = { label: "Motion Spring" }
  ];
}
```

### Step 2: Define Your Default Values

Create a matching text-format protobuf file (e.g.,
`example_config.defaults.txtpb`). You **must** include the `# proto-message:`
header specifying the full proto message type path.

```protobuf
# proto-file: example_config.proto
# proto-message: com.android.mechanics.demo.demos.ExampleConfig

value: 50.0
spring: {
  damping_ratio: 0.7
  stiffness_ratio: 200.0
}
```

### Step 3: Integrate Into the Build Systems

This needs to be done once per target package. Multiple tunable protos are
supported within each package.

#### A. Soong Configuration (`Android.bp`)

The codegen tool (`definitions_generator.py`) automatically produces **both**
the reactive Kotlin definitions and the compiled Java lite protobuf classes
inside a single `.srcjar`.

By inheriting the shared `tunable_definitions_defaults` target, the build system
automatically injects a global empty dummy file (to force activation of the
Kotlin compiler toolchain) and includes all mandatory core static libraries
transparently.

```soong
genrule {
    name: "MyComponent_tunable_gen",
    defaults: ["tunable_definitions_gen_defaults"],
    srcs: [
        "src/tunable/*.proto",
        "src/tunable/*.defaults.txtpb",
    ],
    out: ["MyComponent_tunable_definitions.srcjar"],
}

java_library {
    name: "MyComponent_tunable",
    defaults: ["tunable_definitions_defaults"],
    srcs: [
        ":MyComponent_tunable_gen",
    ],
}
```

#### B. Sonata Configuration (`build.gradle.kts` Override)

In Sonata, the code-generation must be configured manually; the
`MyComponent_tunable` target defined in soong must be re-defined for gradle with
a [cusom override](go/sonata-broken#custom-overrides). Add the following
`build.gradle.kts` override file:

```kotlin
import com.android.sonata.settings.tunable.generateTunableDefinitionsAndProtos

generateTunableDefinitionsAndProtos(
    tunableProtosDirectory = androidBuildTop().resolve("path/to/your/component/src/tunable/")
)
```

### Step 4: Consume the Tunable Configuration in Compose

Once built, the generated functions are available under your declared package
namespace. You can consume the configuration transparently as a standard Compose
state delegate:

```kotlin
package com.android.mechanics.demo.demos

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier

@Composable
fun MyWidget(modifier: Modifier = Modifier) {
    // Automatically hooks into the live registry; updates trigger recomposition
    val config by exampleConfigAsState()

    Text(text = "Current Value: ${config.value}")
    Text(text = "Spring Damping: ${config.spring.damping_ratio}")
}
```

### For Tooling (Client Side)

A generic Web UI and CLI allows querying / updating the values. It is available
at http://tunable.teams.x20web.corp.google.com

1.  **Discover**: List all settings starting with `tunable_` to find active
    units.
2.  **Inspect**: Read `tunable_{ID}_schema`, decode it from Base64, and parse it
    as a `DescriptorProto` to understand the message structure and custom
    metadata options.
3.  **Update**: To change a value, serialize the updated message to Base64 and
    write it: `bash adb shell settings put global tunable_{ID} <Base64_String>`

## 3. Architectural Summary: How & Why Things Are Done

### Overview

Protocol Buffers give use a well known, back-and-forward compatible wire format,
that is well understood. Additionally, with the descriptor protocol buffer, we
can annotate the definition with some lightweight metadata, just enough to make
a UI useful. Protocol buffers are also perfect to share presets between
collaborators.

### Approach

For tunables, I decided to strictly separate the metadata annotations from the
reusable message types (such as spring parameters). That allows proto
compilation to only point to the metadata as includes, while the generated code
never requires these Metadata message classes. This is also required, since
Sonata adds a dependency to "com.google.protobuf:protobuf-javalite", which does
include the Descriptor message classes, whereas on soong they are never included.

1.  **Schema / Options (`src/schema/proto/`)**: Contains custom protobuf
    extensions extending `FieldOptions` and `MessageOptions` (e.g.,
    `tunable_field`, `tunable_number`). These allow developers to add rich
    metadata (labels, descriptions, min/max bounds) directly into the proto
    files.
2.  **Types (`src/types/proto/`)**: Contains the reusable, standard data
    structures used as fields (e.g., `SpringParameters`).

I decided to work around the Descriptor issues in Soong since I do not need it
at runtime - its only needed on the client side. Thus, at compilation time, I
generate a Base64 serialized descriptor, and just pass the serialized version to
the clients. That was the main reason to go with code-generation from the start.

A host tool (`definitions_generator.py`) processes the user's configuration
proto alongside a text-format defaults file (`.defaults.txtpb`). It packs the
full proto schema descriptor and default values into base64 binary payloads
embedded inside a generated Kotlin file. - It automatically generates an
extension property on `TunableRegistry` for synchronized lookups. - It generates
a `@Composable` function `[unitName]AsState()` for immediate, reactive
consumption in Compose layouts.

```mermaid
graph TD
    subgraph Framework Protos
        Schema["src/schema/proto<br>tunables.proto<br>common_options.proto"] -->|References| Descriptor["google/protobuf/descriptor.proto"]
        Types["src/types/proto<br>springs.proto"] -->|No Descriptor Reference| TypesJar["com.android.tunable_types JAR"]
    end

    subgraph User Component
        UserProto["my_config.proto"] -->|Imports Extensions| Schema
        UserProto -->|Uses Data Types| Types
        UserDefaults["my_config.defaults.txtpb"] --> Generator["definitions_generator.py"]
        UserProto --> Generator
    end

    Generator -->|Code Gen| Srcjar["Packed .srcjar (Kotlin + Java Lite Protos)"]
    Srcjar -->|Compiled into| UserLib["User Tunable Library"]
    TypesJar -->|Linked into| UserLib
```

--------------------------------------------------------------------------------

#### Storage & Protocol

The system uses `Settings.Global` as the communication bus. All binary data
(Protobuf messages and descriptors) are **Base64-encoded** (using `URL_SAFE` and
`NO_WRAP` flags).

For a tunable unit with ID `{ID}`, the following keys are used:

| Key                   | Description              | Content                   |
| :-------------------- | :----------------------- | :------------------------ |
| `tunable_{ID}`        | The current value of the | Base64-encoded serialized |
:                       : tunable unit.            : Protobuf message.         :
| `tunable_{ID}_schema` | The reflection schema    | Base64-encoded            |
:                       : for the unit.            : `DescriptorProto`.        :

Writing to `Settings.Global` requires the
`android.permission.WRITE_SECURE_SETTINGS` permission, which is typically
available to system applications (like SystemUI) or granted via ADB for
development.
