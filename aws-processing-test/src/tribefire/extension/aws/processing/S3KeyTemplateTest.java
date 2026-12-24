// SPDX-License-Identifier: Apache-2.0
package tribefire.extension.aws.processing;

import java.io.*;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.*;
import com.braintribe.gm.model.reason.essential.InvalidArgument;
import com.braintribe.model.aws.resource.S3Source;
import com.braintribe.model.processing.aws.connect.S3Connector;
import com.braintribe.model.resource.Resource;
import hiconic.rx.resource.model.api.*;

public class S3KeyTemplateTest {
    private Resource resource(String name) { var resource=Resource.createTransient(()->new ByteArrayInputStream("payload".getBytes(StandardCharsets.UTF_8)));resource.setName(name);return resource; }
    private String render(String template,String name,String hint) { return S3KeyTemplate.parse(template).get().render(resource(name),hint,"prefix","2026/12/24/12","upload-123").get(); }

    @Test public void supportsCanonicalPrefixSuffixAndFolderLayouts() {
        String path="repo/org/example/library/1.0";
        assertEquals("prefix/"+path+"/upload-123-library-1.0.jar",render("${path}/${uploadId}-${fullFileName}","library-1.0.jar",path));
        assertEquals("prefix/"+path+"/library-1.0-upload-123.jar",render("${path}/${fileName}-${uploadId}.${fileExtension}","library-1.0.jar",path));
        assertEquals("prefix/"+path+"/library-1.0.jar",render("${path}/${fullFileName}","library-1.0.jar",path));
        assertEquals("prefix/"+path+"/upload-123/library-1.0.jar",render(S3KeyTemplate.DEFAULT,"library-1.0.jar",path));
    }
    @Test public void fallsBackToUtcDirectoriesAndHandlesNamesWithoutExtensions() {
        assertEquals("prefix/2026/12/24/12/upload-123/LICENSE",render(S3KeyTemplate.DEFAULT,"LICENSE",null));
        assertEquals("prefix/2026/12/24/12/upload-123/.config",render(S3KeyTemplate.DEFAULT,".config",""));
        assertEquals("prefix/p/upload-123/resource",render(S3KeyTemplate.DEFAULT,null,"p"));
        assertEquals("prefix/p/a.tar-upload-123.gz",render("${path}/${fileName}-${uploadId}.${fileExtension}","a.tar.gz","p"));
    }
    @Test public void rejectsUnknownVariablesAndMalformedTemplatesWithReasons() {
        for(String source:List.of("${unknown}","${path","${}","")) {
            var parsed=S3KeyTemplate.parse(source);assertTrue(source,parsed.isUnsatisfied());assertTrue(parsed.whyUnsatisfied() instanceof InvalidArgument);
        }
    }
    @Test public void validatesPathsAndByteLengthsWithoutLossySanitization() {
        var template=S3KeyTemplate.parse("${path}/${fullFileName}").get();
        for(String path:List.of("/absolute","a/../b","a/./b","a//b","a\\b","a/","a\nb"))assertTrue(path,template.render(resource("file.jar"),path,null,"date","id").isUnsatisfied());
        assertEquals("préfêxe/ä/файл.jar",template.render(resource("файл.jar"),"ä","préfêxe","date","id").get());
        assertTrue(template.render(resource("a.jar"),"ä".repeat(511),null,"date","id").isUnsatisfied());
        assertEquals("p/${uploadId}.jar",template.render(resource("${uploadId}.jar"),"p",null,"date","id").get());
    }
    @Test public void preservesLegacyKeysAndKeepsHintedUploadsUniqueByDefault() {
        var storage=new S3ResourceStorage();storage.setKeyPrefix("legacy");var request=StoreResourcePayload.T.create();request.setData(resource("a.jar"));request.getData().setId("resource-id");
        assertTrue(storage.key(request).get().matches("legacy/\\d{4}/\\d{2}/\\d{2}/\\d{2}/[0-9a-f-]{36}/resource-id/a.jar"));
        request.setStoragePath("repo/g/a/1");String first=storage.key(request).get(),second=storage.key(request).get();assertTrue(first.startsWith("legacy/repo/g/a/1/"));assertTrue(first.endsWith("/a.jar"));assertNotEquals(first,second);
        storage.setKeyTemplate("${path}/${fullFileName}");assertEquals("legacy/repo/g/a/1/a.jar",storage.key(request).get());assertEquals(storage.key(request).get(),storage.key(request).get());
    }
    @Test public void validatesBeforeOpeningAndReturnsTheActualLocatorUsedForDeletion() {
        var opened=new AtomicInteger();var transferred=new ArrayList<String>();var deleted=new ArrayList<String>();
        var connector=(S3Connector)Proxy.newProxyInstance(S3Connector.class.getClassLoader(),new Class<?>[]{S3Connector.class},(proxy,method,args)->{
            if(method.getName().equals("uploadFile")){transferred.add((String)args[1]);assertEquals("payload",new String(((InputStream)args[2]).readAllBytes(),StandardCharsets.UTF_8));return null;}
            if(method.getName().equals("deleteFile")){deleted.add((String)args[1]);return null;}
            throw new AssertionError(method.getName());
        });
        var storage=new S3ResourceStorage();storage.setS3Connection(connector);storage.setBucketName("bucket");storage.setKeyPrefix("prefix");storage.setKeyTemplate("${path}/${fullFileName}");
        var resource=Resource.createTransient(()->{opened.incrementAndGet();return new ByteArrayInputStream("payload".getBytes(StandardCharsets.UTF_8));});resource.setName("a.jar");var request=StoreResourcePayload.T.create();request.setData(resource);request.setStoragePath("../bad");assertTrue(storage.storePayload(request).isUnsatisfied());assertEquals(0,opened.get());assertTrue(transferred.isEmpty());
        request.setStoragePath("repo/g/a/1");var source=(S3Source)storage.storePayload(request).get().getResourceSource();assertEquals("prefix/repo/g/a/1/a.jar",source.getKey());assertEquals(List.of(source.getKey()),transferred);
        storage.setKeyPrefix("changed");var remove=DeleteResourcePayload.T.create();remove.setResourceSource(source);assertTrue(storage.deletePayload(remove).get().getDeleted());assertEquals(transferred,deleted);
    }
    @Test public void yamlConfigurationPreservesStorageVariablesThroughItsOwnPlaceholderLayer() {
        String yaml="storageId: test\nawsConnectionId: test\nbucketName: test-bucket\nkeyTemplate: '$${path}/$${uploadId}-$${fullFileName}'\n";
        var loader=new com.braintribe.gm.config.yaml.ModeledYamlConfigurationLoader().variableResolver(name->{throw new AssertionError("Storage variable must not resolve as an environment property: "+name);});
        var loaded=loader.loadConfig(tribefire.extension.aws.model.configuration.S3ResourceStorage.T,()->new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));
        assertTrue(loaded.isUnsatisfied()?loaded.whyUnsatisfied().stringify():"",loaded.isSatisfied());
        assertEquals("${path}/${uploadId}-${fullFileName}",loaded.get().getKeyTemplate());
        assertEquals("prefix/p/upload-123-a.jar",render(loaded.get().getKeyTemplate(),"a.jar","p"));
    }

}
