// ============================================================================
// Copyright BRAINTRIBE TECHNOLOGY GMBH, Austria, 2002-2022
// 
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
// 
//     http://www.apache.org/licenses/LICENSE-2.0
// 
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.
// ============================================================================
package com.braintribe.model.aws.resource;

import com.braintribe.model.generic.annotation.meta.MaxLength;
import com.braintribe.model.generic.reflection.EntityType;
import com.braintribe.model.generic.reflection.EntityTypes;
import com.braintribe.model.resource.source.ResourceSource;

public interface S3Source extends ResourceSource {

	final EntityType<S3Source> T = EntityTypes.T(S3Source.class);
	
	/** S3 permits at most 1024 UTF-8 bytes; character capacity must not impose a lower limit. */
	@MaxLength(1024)
	String getKey();
	void setKey(String key);
	
	String getBucketName();
	void setBucketName(String bucketName);
	
}
