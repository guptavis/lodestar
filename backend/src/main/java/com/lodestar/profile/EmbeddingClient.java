package com.lodestar.profile;

import java.util.List;

public interface EmbeddingClient {

    List<float[]> embed(List<String> texts);
}
