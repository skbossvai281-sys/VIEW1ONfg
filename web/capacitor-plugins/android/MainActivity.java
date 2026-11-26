package com.view1on;

import android.os.Bundle;
import com.getcapacitor.BridgeActivity;
import com.view1on.plugins.NovaVideoEditorPlugin;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(NovaVideoEditorPlugin.class);
        super.onCreate(savedInstanceState);
    }
}
