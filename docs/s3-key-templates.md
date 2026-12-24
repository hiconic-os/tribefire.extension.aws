# S3 resource key layouts

`StoreResourcePayload.storagePath` is an optional logical directory hint. The filename remains
`Resource.name`. It is not a request to overwrite an object and does not guarantee a physical key.
Always use the returned `ResourceSource` for retrieval and deletion.

The S3 storage configuration supports an optional `keyTemplate`, relative to `keyPrefix`:

```yaml
keyPrefix: pocidade
keyTemplate: '$${path}/$${uploadId}-$${fullFileName}'
```

| Variable | Meaning |
| --- | --- |
| `path` | The request's nonblank `storagePath`, otherwise the current UTC directory `yyyy/MM/dd/HH` |
| `uploadId` | A fresh UUID for this storage operation |
| `fullFileName` | The resource's basename, including extension; `resource` when unnamed |
| `fileName` | Basename without its final extension; `.config` has no extension |
| `fileExtension` | Final extension without its dot, or an empty string |
| `resourceId` | The resource's ID; requesting this variable without an ID is an error |

RX configuration itself expands placeholders. In a YAML configuration, `$$` escapes a dollar
sign for that outer layer, so the S3 expert receives `${path}/${uploadId}-${fullFileName}`.
Programmatic `setKeyTemplate` calls use the unescaped template directly.

Supported templates as received by the S3 expert include:

```text
${path}/${uploadId}-${fullFileName}
${path}/${fileName}-${uploadId}.${fileExtension}
${path}/${uploadId}/${fullFileName}
${path}/${fullFileName}
```

Templates use GM's minimal `Template` parser. They support text, `${variable}` substitutions and
`$$` for a literal dollar sign, not arbitrary expressions. The template is parsed/validated once
at configuration time. Variable values are never parsed again. Syntax errors and unknown
variables produce `InvalidArgument` Reasons. Invalid request paths are rejected before opening
an input stream or uploading anything.

Without a template and without a path hint, the previous UTC/UUID/resource-ID/name strategy is
unchanged. With a hint but no template, the default is `${path}/${uploadId}/${fullFileName}`.
A blank hint behaves like an absent hint. Setting a template changes future writes only; existing
S3 sources still carry their original bucket and key.

Explicit template keys preserve Unicode and punctuation instead of silently sanitizing them into
potential collisions. They must be relative slash paths without empty, dot or parent segments,
backslashes, or control characters. Keys exceeding 1024 UTF-8 bytes are rejected, not truncated.
`Resource.name` may historically contain a directory; only its basename is used by templates.
The configured prefix stays outside all request-provided directory hints.

## Key reuse and lifecycle

Including `uploadId` is the safe generic default: old and new sources retain independent payloads.
A template without it deliberately permits reuse of a key. The current connector uploads to that
key and does not establish a version-bound ResourceSource or conditional deletion protocol.
The caller therefore owns overwrite, concurrent write, rollback and delayed-deletion semantics.
Having only one currently visible artifact at a coordinate does not by itself ensure those
semantics: an older source can still exist in a transfer, cleanup queue or failed transaction.
Do not switch an existing application to bare canonical keys until its lifecycle handles this.

UTC directories are organizational prefixes in S3, not a requirement to avoid conventional
filesystem directory limits. The generic hint can also benefit other storage implementations;
implementations which ignore it remain valid and backward compatible.
