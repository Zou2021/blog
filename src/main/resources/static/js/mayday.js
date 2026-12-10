/**http://view.jqueryfuns.com/%E9%A2%84%E8%A7%88%2D/2016/6/6/4acd3731999352ee27d3e4fb759f5dcc/
 *
 * warning
 * success
 * info
 * error
 * */
function showMsg(text, icon, hideAfter) {
	$.toast({
		text : text,
		// 不要「提示」标题：每条都一样，只占一行（2026-10-07）
		heading : false,
		icon : icon,
		showHideTransition : 'slide',
		allowToastClose : true,
		hideAfter : hideAfter,
		stack : 5,
		position : 'top-center',
		textAlign : 'left',
		loader : true,
		loaderBg : 'rgba(255, 255, 255, .55)',
	});
}
//点击按钮以后设置按钮为不可点击，修改文字
function loadingText(btnId,text){
	 $("#"+btnId+"").attr("disabled","");
	 $("#"+btnId+"").text(text);
}
//回滚原本状态
function loadingBack(btnId,text){
	$("#"+btnId+"").removeAttr("disabled");
	$("#"+btnId+"").text(text);
}
