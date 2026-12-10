(() => {
    const root = document.querySelector('#game-management');
    const find = selector => root.querySelector(selector);
    const fields = {
        overview: 'totalUsers enabledUsers newUsersToday onlinePlayers activeRooms playingRooms totalRounds finishedRoundsToday messagesToday totalPoints',
        users: 'id username nickname role enabled points createdAt lastLoginAt',
        rooms: 'roomCode name status ownerNickname inviteOnly memberCount onlineCount maxPlayers baseBet maxBlindBet updatedAt',
        rounds: 'roomCode roomName roundNo status pot winnerNickname finishReason startedAt endedAt',
        chats: 'roomCode roomName senderNickname content createdAt',
        audit: 'actorUsername actionType targetType targetId detail createdAt'
    };
    const labels = {
        totalUsers:'用户总数',enabledUsers:'启用账号',newUsersToday:'今日新增',onlinePlayers:'在线玩家',activeRooms:'活跃房间',playingRooms:'进行中房间',totalRounds:'累计对局',finishedRoundsToday:'今日结算',messagesToday:'今日消息',totalPoints:'积分总量',
        id:'编号',username:'用户名',nickname:'昵称',role:'游戏角色',enabled:'账号状态',points:'积分',createdAt:'创建时间',lastLoginAt:'最近登录',roomCode:'房间号',name:'房间名称',roomName:'房间名称',status:'状态',ownerNickname:'房主',inviteOnly:'仅限邀请',memberCount:'人数',onlineCount:'在线',maxPlayers:'人数上限',baseBet:'底注',maxBlindBet:'暗注上限',updatedAt:'更新时间',roundNo:'局次',pot:'底池',winnerNickname:'赢家',finishReason:'结束原因',startedAt:'开始时间',endedAt:'结束时间',senderNickname:'发送人',content:'消息',actorUsername:'管理员',actionType:'操作',targetType:'对象类型',targetId:'对象编号',detail:'记录'
    };
    const states = {WAITING:'等待中',PLAYING:'进行中',SETTLING:'结算中',FINISHED:'已结束',CLOSED:'已关闭',ADMIN:'管理员',USER:'玩家',true:'启用',false:'停用'};
    const form=find('#module-filter'), result=find('#module-results'), dialog=find('dialog'), change=find('#change-user');
    let view='overview', page=0, generation=0, target, action;
    function node(tag,text) {const el=document.createElement(tag);if(text!=null)el.textContent=text;return el;}
    function value(key, raw) {
        if(raw==null||raw==='')return '—';
        if(key==='inviteOnly')return raw?'是':'否';
        if(key.endsWith('At'))return new Date(raw).toLocaleString('zh-CN');
        return Object.prototype.hasOwnProperty.call(states,raw)?states[raw]:String(raw);
    }
    function controls(cell,user) {
        for(const [key,title] of [['points-adjustments','调整积分'],['enabled',user.enabled?'停用':'启用'],['password-reset','重置密码']]){
            const button=node('button',title);button.type='button';cell.append(button);
            button.onclick=()=>{
                action=key;target=user;change.reset();change.querySelector('p[role=alert]').textContent='';
                change.querySelector('h2').textContent=title;find('#target-user').textContent=user.username+' · '+user.nickname;
                const input=change.elements.value;
                find('#value-label').hidden=key==='enabled';input.required=key!=='enabled';input.type=key==='points-adjustments'?'number':'password';
                find('#value-label span').textContent=key==='points-adjustments'?'调整积分（可填负数）':'新密码（8 至 72 字节）';
                dialog.showModal();
            };
        }
    }
    function render(data){
        const keys=fields[view].split(' ');result.replaceChildren();
        if(view==='overview'){
            const dl=node('dl');dl.className='module-metrics';for(const k of keys){const item=node('div');item.append(node('dt',labels[k]),node('dd',value(k,data[k])));dl.append(item);}result.append(dl);return;
        }
        const rows=data.content||[];if(!rows.length){result.append(node('p','没有符合条件的记录。'));return;}
        const table=node('table');table.className='module-table';const header=table.createTHead().insertRow();
        for(const k of keys)header.append(node('th',labels[k]));if(view==='users')header.append(node('th','操作'));
        const body=table.createTBody();for(const record of rows){const row=body.insertRow();for(const k of keys){const cell=row.insertCell();cell.dataset.label=labels[k];cell.textContent=value(k,record[k]);}if(view==='users'){const cell=row.insertCell();cell.dataset.label='操作';controls(cell,record);}}
        result.append(table);
    }
    async function load(){
        const run=++generation;find('#module-state').textContent='正在加载…';result.replaceChildren();find('#module-pages').hidden=true;
        const query=new URLSearchParams({page:String(page),size:'20'});
        if(!form.hidden && form.elements.query.value.trim())query.set('query',form.elements.query.value.trim());
        if(!find('#state-label').hidden && form.elements.state.value)query.set(view==='users'?'enabled':'status',form.elements.state.value);
        try{
            const response=await managedFetch('/admin/zjh/api/'+view+'?'+query);if(!response.ok)throw new Error('读取失败，请刷新重试。');
            const data=await response.json();if(run!==generation)return;render(data);find('#module-state').textContent='';
            if(view!=='overview'){find('#module-pages').hidden=false;find('#previous').disabled=page===0;find('#next').disabled=data.last;find('#module-pages span').textContent='第 '+(page+1)+' 页 · 共 '+data.totalElements+' 条';}
        }catch(e){if(run===generation)find('#module-state').textContent=e.message;}
    }
    function select(next){
        view=next;page=0;form.reset();form.hidden=['overview','audit'].includes(view);
        for(const button of root.querySelectorAll('[data-view]'))button.setAttribute('aria-pressed',String(button.dataset.view===view));
        const values={users:['true','false'],rooms:['WAITING','PLAYING','CLOSED'],rounds:['PLAYING','SETTLING','FINISHED']}[view]||[];
        form.elements.state.replaceChildren(new Option('全部',''),...values.map(v=>new Option(states[v],v)));find('#state-label').hidden=!values.length;load();
    }
    root.querySelectorAll('[data-view]').forEach(button=>button.onclick=()=>select(button.dataset.view));
    form.onsubmit=e=>{e.preventDefault();page=0;load();};
    find('#previous').onclick=()=>{if(page>0){page--;load();}};find('#next').onclick=()=>{page++;load();};
    find('#cancel-change').onclick=()=>dialog.close();
    change.onsubmit=async e=>{
        e.preventDefault();const submit=change.querySelector('button[type=submit]');if(submit.disabled)return;
        const payload={reason:change.elements.reason.value.trim()};const v=change.elements.value.value;
        if(action==='enabled')payload.enabled=!target.enabled;
        if(action==='points-adjustments')payload.amount=Number(v);
        if(action==='password-reset')payload.newPassword=v;
        submit.disabled=true;
        try{const r=await managedFetch('/admin/zjh/api/users/'+target.id+'/'+action,{method:action==='enabled'?'PATCH':'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(payload)});
            if(!r.ok){const err=await r.json().catch(()=>({}));throw new Error(err.message||'操作未完成，请核对后重试。');}
            dialog.close();load();
        }catch(err){change.querySelector('p[role=alert]').textContent=err.message;}finally{submit.disabled=false;}
    };
    select('overview');
})();
