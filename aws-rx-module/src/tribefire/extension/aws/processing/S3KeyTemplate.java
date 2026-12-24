// SPDX-License-Identifier: Apache-2.0
package tribefire.extension.aws.processing;

import java.nio.charset.StandardCharsets;
import java.util.Set;
import com.braintribe.gm.model.reason.Maybe;
import com.braintribe.gm.model.reason.Reasons;
import com.braintribe.gm.model.reason.essential.InvalidArgument;
import com.braintribe.model.generic.template.Template;
import com.braintribe.model.resource.Resource;

/** A compiled GM string template. Values are substituted once and never interpreted as templates. */
final class S3KeyTemplate {
    static final String DEFAULT = "${path}/${uploadId}/${fullFileName}";
    private static final Set<String> VARIABLES = Set.of("path", "uploadId", "fullFileName", "fileName", "fileExtension", "resourceId");
    private final Template template;

    private S3KeyTemplate(Template template) { this.template = template; }

    static Maybe<S3KeyTemplate> parse(String source) {
        try {
            if (source == null || source.isBlank()) throw new IllegalArgumentException("A nonempty key template is required");
            Template template = Template.parse(source);
            for (var fragment : template.fragments())
                if (fragment.isPlaceholder() && !VARIABLES.contains(fragment.getText()))
                    throw new IllegalArgumentException("Unknown variable " + fragment.getText() + "; supported: path, uploadId, fullFileName, fileName, fileExtension, resourceId");
            return Maybe.complete(new S3KeyTemplate(template));
        } catch (IllegalArgumentException error) {
            return Reasons.build(InvalidArgument.T).text("Invalid S3 key template: " + error.getMessage()).toMaybe();
        }
    }

    Maybe<String> render(Resource resource, String storagePath, String prefix, String datePath, String uploadId) {
        try {
            String path = storagePath == null || storagePath.isBlank() ? datePath : storagePath;
            validatePath(path);
            String name = resource.getName();
            if (name == null || name.isBlank()) name = "resource";
            // Resource.name is a display name and may historically contain a path.
            name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
            validatePath(name);
            final String fullName = name;
            final int dot = name.lastIndexOf('.');
            String relative = template.evaluate(variable -> switch (variable) {
                case "path" -> path;
                case "uploadId" -> uploadId;
                case "fullFileName" -> fullName;
                case "fileName" -> dot > 0 ? fullName.substring(0, dot) : fullName;
                case "fileExtension" -> dot > 0 ? fullName.substring(dot + 1) : "";
                case "resourceId" -> {
                    if (resource.getId() == null) throw new IllegalArgumentException("resourceId requires a resource with an id");
                    yield resource.getId().toString();
                }
                default -> throw new IllegalArgumentException("Unknown template variable");
            });
            String key = prefix == null || prefix.isEmpty() ? relative : prefix + "/" + relative;
            validatePath(key);
            if (key.getBytes(StandardCharsets.UTF_8).length > 1024)
                throw new IllegalArgumentException("Rendered key exceeds 1024 UTF-8 bytes; keys are not silently truncated");
            return Maybe.complete(key);
        } catch (IllegalArgumentException error) {
            return Reasons.build(InvalidArgument.T).text("Invalid S3 storage path or key: " + error.getMessage()).toMaybe();
        }
    }

    private static void validatePath(String path) {
        if (path == null || path.isBlank() || path.startsWith("/") || path.endsWith("/") || path.indexOf('\\') >= 0)
            throw new IllegalArgumentException("A nonempty relative slash path without a leading or trailing slash is required");
        for (String segment : path.split("/", -1))
            if (segment.isBlank() || segment.equals(".") || segment.equals(".."))
                throw new IllegalArgumentException("Empty, dot and parent path segments are not allowed");
        if (path.codePoints().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Control characters are not allowed in keys");
    }
}
