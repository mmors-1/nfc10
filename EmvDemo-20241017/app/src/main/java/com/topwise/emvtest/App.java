package com.topwise.emvtest;

import android.app.Application;
import android.view.View;
import android.widget.Toast;

import com.topwise.emvtest.device.Device;
import com.topwise.emvtest.param.AidParam;
import com.topwise.emvtest.param.CapkParam;
import com.topwise.emvtest.param.SysParam;
import com.topwise.manager.AppLog;
import com.topwise.manager.TopUsdkManage;
import com.topwise.toptool.api.ITool;
import com.topwise.toptool.api.convert.IConvert;
import com.topwise.toptool.api.packer.IPacker;
import com.topwise.toptool.impl.TopTool;

import java.util.List;


/**
 * Creation date：2021/6/23 on 14:05
 * Describe:
 * Author:wangweicheng
 */
public class App extends Application {
    private static final String TAG = App.class.getSimpleName();

    public static App mApp;
    public static TopUsdkManage usdkManage;


    @Override
    public void onCreate() {
        super.onCreate();
        App.mApp = this;
        init();
    }


    private void init(){
        usdkManage = TopUsdkManage.getInstance();
        usdkManage.init(this, new TopUsdkManage.InitListener() {
            @Override
            public void OnConnection(boolean ret) {
                AppLog.i(TAG,"init OnConnection " + ret);
                if (ret){
                    Device.enableHomeAndRecent(true);
                }else{
                    Toast.makeText(App.this,"SDK Bind Failed!",Toast.LENGTH_SHORT).show();
                }
            }
        });

        onInitCAPK();
    }


    public void onInitCAPK(){
        List<String> list;
        CapkParam capkParam = new CapkParam();
        capkParam.init(this);
        capkParam.saveAll();
        AidParam aidParam = new AidParam();
        aidParam.init(this);
        aidParam.saveAll();
    }


}
